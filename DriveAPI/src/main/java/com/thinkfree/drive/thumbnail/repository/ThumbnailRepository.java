package com.thinkfree.drive.thumbnail.repository;

import static com.thinkfree.drive.jooq.Tables.TB_RESOURCE;
import static com.thinkfree.drive.jooq.Tables.TB_THUMBNAIL;

import com.thinkfree.drive.resource.enums.ResourceType;
import com.thinkfree.drive.thumbnail.model.ThumbnailStatus;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/** 썸네일 상태(tb_thumbnail)와 만들 파일의 현재 상태(tb_resource, 읽기 전용) */
@Repository
@RequiredArgsConstructor
public class ThumbnailRepository {

    /** 만들다 죽기를 되풀이해 포기한 이유 — 파일이 아니라 서버 탓(메모리·디스크 부족)일 수 있어 시간이 지나면 다시 해 본다 */
    public static final String CRASHED = "CRASHED";

    private final DSLContext dsl;

    /** 지금 내용 — 휴지통 파일도 미리 볼 수 있어 함께 만든다 */
    public Optional<Source> findSource(int userSeq, long resourceSeq) {
        var r = TB_RESOURCE;
        return dsl.select(r.RESOURCE_SAVE_NAME, r.EXT, DSL.coalesce(r.SIZE_BYTE, 0L))
                .from(r)
                .where(r.USER_SEQ.eq(userSeq))
                .and(r.RESOURCE_SEQ.eq(resourceSeq))
                .and(r.RESOURCE_TYPE.eq(ResourceType.FILE))
                .and(r.RESOURCE_SAVE_NAME.isNotNull())
                .fetchOptional(row -> new Source(row.value1(), row.value2(), row.value3()));
    }

    /** @param crashedBefore 이보다 먼저 {@link #CRASHED} 로 포기한 행은 없는 것으로 본다 */
    public Optional<ThumbnailStatus> findStatus(String storageKey, Instant crashedBefore) {
        return dsl.select(TB_THUMBNAIL.STATUS)
                .from(TB_THUMBNAIL)
                .where(TB_THUMBNAIL.STORAGE_KEY.eq(storageKey))
                .andNot(crashed(crashedBefore))
                .fetchOptional(TB_THUMBNAIL.STATUS);
    }

    /**
     * 만들기를 요청한 것으로 남긴다.
     *
     * @return 이번에 이벤트를 보내야 하는지 — 이미 요청했으면 false, 요청한 지 staleBefore 보다 오래됐거나(유실·DLQ) 만들던 워커가 죽었거나, crashedBefore 보다 먼저 {@link #CRASHED} 로 포기했으면 다시 true
     */
    public boolean markRequested(String storageKey, Instant staleBefore, Instant crashedBefore, Instant now) {
        var t = TB_THUMBNAIL;
        var crashed = crashed(crashedBefore);
        return dsl.insertInto(t)
                        .set(t.STORAGE_KEY, storageKey)
                        .set(t.STATUS, ThumbnailStatus.PENDING)
                        .set(t.REQUEST_DATE, now)
                        .set(t.UPDATE_DATE, now)
                        .onConflict(t.STORAGE_KEY)
                        .doUpdate()
                        .set(t.STATUS, ThumbnailStatus.PENDING)
                        .set(t.ATTEMPT, DSL.when(crashed, DSL.inline(0)).otherwise(t.ATTEMPT))
                        .set(t.REQUEST_DATE, now)
                        .setNull(t.CLAIMED_UNTIL)
                        .where(t.STATUS
                                .eq(ThumbnailStatus.PENDING)
                                .and(t.REQUEST_DATE.lt(staleBefore).or(t.CLAIMED_UNTIL.lt(now))))
                        .or(crashed)
                        .execute()
                > 0;
    }

    /**
     * 시도를 시작한다 — claimedUntil 까지 다른 워커는 건너뛴다.
     *
     * @return 끝을 보지 못한 시도 수(이번 포함). 이미 끝났거나 다른 워커가 만드는 중이면 empty
     */
    public Optional<Integer> claim(String storageKey, Instant now, Instant claimedUntil) {
        var t = TB_THUMBNAIL;
        return dsl.insertInto(t)
                .set(t.STORAGE_KEY, storageKey)
                .set(t.STATUS, ThumbnailStatus.PENDING)
                .set(t.ATTEMPT, 1)
                .set(t.CLAIMED_UNTIL, claimedUntil)
                .set(t.REQUEST_DATE, now)
                .set(t.UPDATE_DATE, now)
                .onConflict(t.STORAGE_KEY)
                .doUpdate()
                .set(t.ATTEMPT, t.ATTEMPT.plus(1))
                .set(t.CLAIMED_UNTIL, claimedUntil)
                .set(t.UPDATE_DATE, now)
                .where(t.STATUS.eq(ThumbnailStatus.PENDING))
                .and(t.CLAIMED_UNTIL.isNull().or(t.CLAIMED_UNTIL.lt(now)))
                .returning(t.ATTEMPT)
                .fetchOptional(t.ATTEMPT);
    }

    /**
     * 예외로 끝난 시도 — 바로 다시 할 수 있게 한다.
     *
     * @param counted 시도 수에 남길지. 스토리지·DB 장애는 세지 않는다 — 장애가 길어도 파일을 포기하지 않게
     */
    public void release(String storageKey, boolean counted) {
        var t = TB_THUMBNAIL;
        dsl.update(t)
                .set(t.ATTEMPT, counted ? t.ATTEMPT : DSL.greatest(t.ATTEMPT.minus(1), DSL.inline(0)))
                .setNull(t.CLAIMED_UNTIL)
                .where(t.STORAGE_KEY.eq(storageKey))
                .and(t.STATUS.eq(ThumbnailStatus.PENDING))
                .execute();
    }

    /** 끝나지 않은 행을 트랜잭션이 끝날 때까지 잠근다 — @return 행이 없거나(원본 삭제) 이미 끝났으면 false */
    public boolean lockPending(String storageKey) {
        return dsl.select(TB_THUMBNAIL.STORAGE_KEY)
                .from(TB_THUMBNAIL)
                .where(TB_THUMBNAIL.STORAGE_KEY.eq(storageKey))
                .and(TB_THUMBNAIL.STATUS.eq(ThumbnailStatus.PENDING))
                .forUpdate()
                .fetchOptional()
                .isPresent();
    }

    public void complete(String storageKey, ThumbnailStatus status, String failReason, Instant now) {
        dsl.update(TB_THUMBNAIL)
                .set(TB_THUMBNAIL.STATUS, status)
                .set(TB_THUMBNAIL.FAIL_REASON, failReason)
                .setNull(TB_THUMBNAIL.CLAIMED_UNTIL)
                .set(TB_THUMBNAIL.UPDATE_DATE, now)
                .where(TB_THUMBNAIL.STORAGE_KEY.eq(storageKey))
                .execute();
    }

    /** @return 행이 있던 key */
    public List<String> deleteAll(Collection<String> storageKeys) {
        return dsl.deleteFrom(TB_THUMBNAIL)
                .where(TB_THUMBNAIL.STORAGE_KEY.in(storageKeys))
                .returning(TB_THUMBNAIL.STORAGE_KEY)
                .fetch(TB_THUMBNAIL.STORAGE_KEY);
    }

    private static Condition crashed(Instant before) {
        return TB_THUMBNAIL
                .STATUS
                .eq(ThumbnailStatus.UNAVAILABLE)
                .and(DSL.coalesce(TB_THUMBNAIL.FAIL_REASON, DSL.inline("")).eq(CRASHED))
                .and(TB_THUMBNAIL.UPDATE_DATE.lt(before));
    }

    public record Source(String storageKey, String ext, long sizeByte) {}
}
