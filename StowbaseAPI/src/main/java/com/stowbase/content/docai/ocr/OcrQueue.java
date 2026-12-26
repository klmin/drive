package com.stowbase.content.docai.ocr;

import static com.stowbase.jooq.Tables.TB_DOCUMENT_CHUNK;
import static com.stowbase.jooq.Tables.TB_DOCUMENT_INDEX;
import static com.stowbase.jooq.Tables.TB_OCR_TURN;
import static com.stowbase.jooq.Tables.TB_USER;

import com.stowbase.content.docai.model.DocumentIndexStatus;
import java.time.Instant;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/**
 * OCR 대기열 — PENDING 이거나 읽을 쪽(ocr_pages)이 적힌 tb_document_index 행. 모든 쓰기는 호출부 트랜잭션.
 * 메시지 큐를 따로 두지 않아 "신호는 없는데 대기 중인 파일"이 생기지 않는다.
 */
@Repository
@RequiredArgsConstructor
public class OcrQueue {

    private static final int NO_TENANT = 0;
    private static final int WHOLE_TENANT = 0;

    private final DSLContext dsl;

    /**
     * 파일 하나를 점유한다. 가장 오래전에 차례를 쓴 테넌트 → 그 안에서 가장 오래전에 쓴 사용자 → 먼저 요청한 파일.
     * 아직 차례를 쓴 적이 없으면 맨 앞이다.
     */
    public Optional<OcrClaim> claim(Instant now, Instant claimedUntil) {
        var d = TB_DOCUMENT_INDEX;
        var tenantTurn = TB_OCR_TURN.as("tenant_turn");
        var userTurn = TB_OCR_TURN.as("user_turn");
        Field<Integer> tenantSeq = DSL.coalesce(TB_USER.TENANT_SEQ, DSL.inline(NO_TENANT));
        var next = dsl.select(d.USER_SEQ, d.RESOURCE_SEQ, tenantSeq, d.CLAIMED_UNTIL)
                .from(d)
                .leftJoin(TB_USER)
                .on(TB_USER.USER_SEQ.eq(d.USER_SEQ))
                .leftJoin(tenantTurn)
                .on(tenantTurn.TENANT_SEQ.eq(tenantSeq).and(tenantTurn.USER_SEQ.eq(DSL.inline(WHOLE_TENANT))))
                .leftJoin(userTurn)
                .on(userTurn.TENANT_SEQ.eq(tenantSeq).and(userTurn.USER_SEQ.eq(d.USER_SEQ)))
                .where(isWaiting())
                .and(d.CLAIMED_UNTIL.isNull().or(d.CLAIMED_UNTIL.lt(now)))
                .orderBy(
                        tenantTurn.SERVED_DATE.asc().nullsFirst(),
                        userTurn.SERVED_DATE.asc().nullsFirst(),
                        d.UPDATE_DATE,
                        d.RESOURCE_SEQ)
                .limit(1)
                .forUpdate()
                .of(d)
                .skipLocked()
                .fetchOne();
        if (next == null) {
            return Optional.empty();
        }
        markServed(next.value3(), WHOLE_TENANT, now);
        markServed(next.value3(), next.value1(), now);
        return dsl.update(d)
                .set(d.ATTEMPT, d.ATTEMPT.plus(1))
                .set(d.CLAIMED_UNTIL, claimedUntil)
                .where(d.USER_SEQ.eq(next.value1()))
                .and(d.RESOURCE_SEQ.eq(next.value2()))
                .returning()
                .fetchOptional(r -> new OcrClaim(
                        r.getUserSeq(),
                        r.getResourceSeq(),
                        r.getContentKey(),
                        r.getAttempt(),
                        r.getUpdateDate(),
                        next.value4() != null));
    }

    private void markServed(int tenantSeq, int userSeq, Instant now) {
        var t = TB_OCR_TURN;
        dsl.insertInto(t)
                .set(t.TENANT_SEQ, tenantSeq)
                .set(t.USER_SEQ, userSeq)
                .set(t.SERVED_DATE, now)
                .onConflict(t.TENANT_SEQ, t.USER_SEQ)
                .doUpdate()
                .set(t.SERVED_DATE, now)
                .execute();
    }

    /** 점유한 행을 잠근다 — 뺄지 정하는 동안 복원 이벤트(DocumentMetadataService)가 끼어들지 않게 */
    public void lock(OcrClaim claim) {
        dsl.selectOne()
                .from(TB_DOCUMENT_INDEX)
                .where(isHeldBy(claim))
                .forUpdate()
                .fetch();
    }

    /** 파일 탓이 아닌 이유(스토리지·DB 장애, 서버 종료)로 끝난 시도 — 세지 않고 retryAt 뒤에 다시 읽는다 */
    public void release(OcrClaim claim, Instant retryAt) {
        var d = TB_DOCUMENT_INDEX;
        dsl.update(d)
                .set(d.ATTEMPT, DSL.greatest(d.ATTEMPT.minus(1), DSL.inline(0)))
                .set(d.CLAIMED_UNTIL, retryAt)
                .where(isHeldBy(claim))
                .execute();
    }

    /** 읽을 필요가 없어진 파일(휴지통·새 내용·탐지 끔)을 처리한 적 없는 것으로 되돌린다 — 다시 필요해지면 그때의 이벤트·백필이 처음부터 한다 */
    public void drop(OcrClaim claim) {
        int dropped = dsl.deleteFrom(TB_DOCUMENT_INDEX).where(isHeldBy(claim)).execute();
        if (dropped > 0) { // 일부만 읽힌 PDF 는 읽은 만큼 저장해 두었다
            var c = TB_DOCUMENT_CHUNK;
            dsl.deleteFrom(c)
                    .where(c.USER_SEQ.eq(claim.userSeq()).and(c.RESOURCE_SEQ.eq(claim.resourceSeq())))
                    .execute();
        }
    }

    /** 같은 조건: DocumentIndexState#awaitingOcr */
    private static Condition isWaiting() {
        var d = TB_DOCUMENT_INDEX;
        return d.STATUS.eq(DocumentIndexStatus.PENDING).or(d.OCR_PAGES.isNotNull());
    }

    /**
     * 문서 AI·탐지를 꺼서 읽지 않는다 — 쓰던 본문과 분류는 두고 대기만 푼다. 판이 낮게 남아 다시 켜고 백필하면 처음부터 추출한다.
     *
     * @return 쓰던 본문이 없는 파일이면 false
     */
    public boolean stopWaiting(OcrClaim claim) {
        var d = TB_DOCUMENT_INDEX;
        return dsl.update(d)
                        .setNull(d.OCR_PAGES)
                        .setNull(d.CLAIMED_UNTIL)
                        .where(isHeldBy(claim))
                        .and(d.STATUS.in(DocumentIndexStatus.HAS_CHUNKS))
                        .execute()
                > 0;
    }

    private static Condition isHeldBy(OcrClaim claim) {
        var d = TB_DOCUMENT_INDEX;
        return d.USER_SEQ
                .eq(claim.userSeq())
                .and(d.RESOURCE_SEQ.eq(claim.resourceSeq()))
                .and(d.CONTENT_KEY.eq(claim.contentKey()))
                .and(isWaiting())
                .and(d.ATTEMPT.eq(claim.attempt()));
    }
}
