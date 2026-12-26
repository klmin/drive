package com.stowbase.content.pii.query;

import static com.stowbase.jooq.Tables.TB_DOCUMENT_INDEX;
import static com.stowbase.jooq.Tables.TB_PII_SCAN;
import static com.stowbase.jooq.Tables.TB_RESOURCE;
import static com.stowbase.jooq.Tables.TB_USER;

import com.stowbase.common.jooq.JooqCursors;
import com.stowbase.content.docai.model.DocumentIndexState;
import com.stowbase.content.docai.model.DocumentIndexStatus;
import com.stowbase.content.pii.detect.PiiDetector;
import com.stowbase.content.render.PageRenderer;
import com.stowbase.drive.partition.PartitionKey;
import com.stowbase.drive.resource.enums.ResourceType;
import com.stowbase.drive.resource.insight.PiiFinding;
import com.stowbase.drive.resource.insight.PiiLevel;
import com.stowbase.drive.resource.insight.PiiType;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.JSONB;
import org.jooq.impl.DSL;
import org.jooq.impl.SQLDataType;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * 읽기 화면용 — 파일의 '지금 내용'(resource_save_name)에 붙은 결과를 본다. 옛 내용의 결과는 나오지 않는다.
 * <ul>
 *   <li>목록·상세의 표시</li>
 *   <li>관리자: 테넌트 등급별 파일 수, 고위험 파일 목록, 백필 대상</li>
 * </ul>
 */
@Repository
@RequiredArgsConstructor
public class PiiQueryRepository {

    /** 결과가 없는(검사 전) 파일의 집계 키 */
    public static final String UNSCANNED = "UNSCANNED";

    private static final TypeReference<Map<PiiType, Integer>> COUNTS = new TypeReference<>() {};

    private final DSLContext dsl;
    private final JsonMapper jsonMapper;

    /** 목록 — 결과가 있는 파일만 담는다 */
    public Map<PartitionKey, PiiLevel> findCurrentLevels(Collection<PartitionKey> files) {
        if (files.isEmpty()) {
            return Map.of();
        }
        var r = TB_RESOURCE;
        var s = TB_PII_SCAN;
        var keys = files.stream()
                .map(k -> DSL.row(k.sharedByUserSeq(), k.resourceSeq()))
                .toList();
        return dsl.select(r.USER_SEQ, r.RESOURCE_SEQ, s.LEVEL)
                .from(r)
                .join(s)
                .on(s.CONTENT_KEY.eq(r.RESOURCE_SAVE_NAME))
                .where(DSL.row(r.USER_SEQ, r.RESOURCE_SEQ).in(keys))
                .fetchMap(t -> new PartitionKey(t.value1(), t.value2()), t -> t.value3());
    }

    /** 상세 — 유형별 건수·처음 찾은 쪽·일부만 검사 */
    public Optional<PiiFinding> findCurrent(PartitionKey file) {
        var r = TB_RESOURCE;
        var s = TB_PII_SCAN;
        return dsl.select(s.LEVEL, s.COUNTS, s.FIRST_PAGE, s.TRUNCATED)
                .from(r)
                .join(s)
                .on(s.CONTENT_KEY.eq(r.RESOURCE_SAVE_NAME))
                .where(r.USER_SEQ.eq(file.sharedByUserSeq()))
                .and(r.RESOURCE_SEQ.eq(file.resourceSeq()))
                .fetchOptional(t ->
                        new PiiFinding(t.value1(), counts(t.value2()), t.value3(), Boolean.TRUE.equals(t.value4())));
    }

    /** 테넌트의 휴지통 밖 파일 수 — 등급별, 결과가 없으면 {@link #UNSCANNED} */
    public Map<String, Long> countByLevelOfTenant(int tenantSeq) {
        var r = TB_RESOURCE;
        var s = TB_PII_SCAN;
        Field<String> level = DSL.coalesce(s.LEVEL.cast(SQLDataType.VARCHAR), DSL.inline(UNSCANNED));
        Map<String, Long> counts = new LinkedHashMap<>();
        dsl.select(level, DSL.count())
                .from(r)
                .join(TB_USER)
                .on(TB_USER.USER_SEQ.eq(r.USER_SEQ))
                .leftJoin(s)
                .on(s.CONTENT_KEY.eq(r.RESOURCE_SAVE_NAME))
                .where(liveFilesOf(tenantSeq))
                .groupBy(level)
                .orderBy(level)
                .forEach(t -> counts.put(t.value1(), t.value2().longValue()));
        return counts;
    }

    /** 지금 내용이 고위험인 휴지통 밖 파일 — 최근 검사 순 */
    public List<HighFile> findHighOfTenant(int tenantSeq, Cursor after, int limit) {
        var r = TB_RESOURCE;
        var s = TB_PII_SCAN;
        var parent = TB_RESOURCE.as("parent");
        Condition page = after == null
                ? DSL.noCondition()
                : DSL.row(s.SCANNED_DATE, r.RESOURCE_SEQ)
                        .lt(
                                DSL.field(
                                        "CAST({0} AS TIMESTAMPTZ)",
                                        SQLDataType.INSTANT, DSL.val(JooqCursors.timestamp(after.scannedAt()))),
                                DSL.val(after.resourceSeq()));
        return dsl.select(
                        r.USER_SEQ,
                        TB_USER.USER_ID,
                        TB_USER.USER_NAME,
                        r.RESOURCE_SEQ,
                        r.RESOURCE_NAME,
                        parent.FULL_PATH,
                        s.COUNTS,
                        s.FIRST_PAGE,
                        s.TRUNCATED,
                        s.SCANNED_DATE)
                .from(r)
                .join(TB_USER)
                .on(TB_USER.USER_SEQ.eq(r.USER_SEQ))
                .join(s)
                .on(s.CONTENT_KEY.eq(r.RESOURCE_SAVE_NAME))
                .leftJoin(parent)
                .on(parent.USER_SEQ.eq(r.USER_SEQ))
                .and(parent.RESOURCE_SEQ.eq(r.PARENT_FOLDER_SEQ))
                .where(liveFilesOf(tenantSeq))
                .and(s.LEVEL.eq(PiiLevel.HIGH))
                .and(page)
                .orderBy(s.SCANNED_DATE.desc(), r.RESOURCE_SEQ.desc())
                .limit(limit)
                .fetch(t -> new HighFile(
                        t.value1(),
                        t.value2(),
                        t.value3(),
                        t.value4(),
                        t.value5(),
                        t.value6(),
                        counts(t.value7()),
                        t.value8(),
                        Boolean.TRUE.equals(t.value9()),
                        t.value10()));
    }

    /**
     * 백필 대상 — 휴지통 밖 파일 중 지금 내용에 이 판의 결과가 없거나 본문을 다시 추출해야 하는 것({@link DocumentIndexState#outdatedText}). (user_seq, resource_seq) 키셋.
     * 문서 AI 가 이미 처리했지만 본문이 없는 내용(지원하지 않는 형식·너무 큼·실패)은 다시 보내도 결과가 생기지 않아 뺀다.
     * 단, OCR 이면 읽을 수도 있는 그림({@link DocumentIndexState#worthOcr})은 넣는다. OCR 을 기다리는 파일(PENDING)은 읽히면 검사된다.
     */
    public List<PartitionKey> findUnscannedFilesOfTenant(int tenantSeq, PartitionKey after, int limit) {
        var r = TB_RESOURCE;
        var s = TB_PII_SCAN;
        var d = TB_DOCUMENT_INDEX;
        Condition page = after == null
                ? DSL.noCondition()
                : DSL.row(r.USER_SEQ, r.RESOURCE_SEQ).gt(after.sharedByUserSeq(), after.resourceSeq());
        return dsl.select(r.USER_SEQ, r.RESOURCE_SEQ)
                .from(r)
                .join(TB_USER)
                .on(TB_USER.USER_SEQ.eq(r.USER_SEQ))
                .leftJoin(s)
                .on(s.CONTENT_KEY.eq(r.RESOURCE_SAVE_NAME))
                .leftJoin(d)
                .on(d.USER_SEQ.eq(r.USER_SEQ))
                .and(d.RESOURCE_SEQ.eq(r.RESOURCE_SEQ))
                .where(liveFilesOf(tenantSeq))
                .and(s.CONTENT_KEY
                        .isNull()
                        .or(s.DETECTOR_VERSION.lt(
                                DSL.coalesce(d.TEXT_FORMAT, DSL.inline(1)).plus(PiiDetector.versionFor(0))))
                        .or(outdatedText())
                        .or(droppedPartial()))
                .and(d.CONTENT_KEY
                        .isNull()
                        .or(d.CONTENT_KEY.ne(r.RESOURCE_SAVE_NAME))
                        .or(d.STATUS.in(DocumentIndexStatus.HAS_CHUNKS))
                        .or(d.STATUS.eq(DocumentIndexStatus.PENDING).and(d.CHUNK_COUNT.gt(0)))
                        .or(worthOcr()))
                .and(page)
                .orderBy(r.USER_SEQ, r.RESOURCE_SEQ)
                .limit(limit)
                .fetch(t -> new PartitionKey(t.value1(), t.value2()));
    }

    private static Condition outdatedText() {
        var d = TB_DOCUMENT_INDEX;
        return DSL.lower(TB_RESOURCE.EXT)
                .eq(DocumentIndexState.REFORMATTED_EXT)
                .and(d.STATUS.in(DocumentIndexStatus.HAS_CHUNKS))
                .and(d.OCR_PAGES.isNull())
                .and(d.TEXT_FORMAT.lt(DocumentIndexState.TEXT_FORMAT));
    }

    /** 일부만 읽힌 PDF 를 읽은 만큼만 검사하고 OCR 을 기다리다 대기열에서 빠졌다(탐지를 껐다 켬, OcrQueue#drop) */
    private static Condition droppedPartial() {
        return DSL.lower(TB_RESOURCE.EXT)
                .eq(DocumentIndexState.REFORMATTED_EXT)
                .and(TB_DOCUMENT_INDEX.CONTENT_KEY.isNull())
                .and(TB_PII_SCAN.DETECTOR_VERSION.lt(PiiDetector.versionFor(DocumentIndexState.TEXT_FORMAT)));
    }

    private static Condition worthOcr() {
        var d = TB_DOCUMENT_INDEX;
        return DSL.lower(TB_RESOURCE.EXT)
                .in(PageRenderer.EXTENSIONS)
                .and(d.STATUS
                        .eq(DocumentIndexStatus.UNSUPPORTED)
                        .or(d.STATUS
                                .eq(DocumentIndexStatus.FAILED)
                                .and(d.FAIL_REASON.in(DocumentIndexState.WORTH_OCR))));
    }

    private static Condition liveFilesOf(int tenantSeq) {
        var r = TB_RESOURCE;
        return TB_USER.TENANT_SEQ
                .eq(tenantSeq)
                .and(r.RESOURCE_TYPE.eq(ResourceType.FILE))
                .and(r.IS_DELETE.isFalse())
                .and(r.RESOURCE_SAVE_NAME.isNotNull());
    }

    private Map<PiiType, Integer> counts(JSONB json) {
        return json == null ? Map.of() : jsonMapper.readValue(json.data(), COUNTS);
    }

    /** 고위험 목록 커서 — 직전 페이지 마지막 행의 검사 시각(응답 그대로)과 파일 */
    public record Cursor(Object scannedAt, long resourceSeq) {}

    public record HighFile(
            int userSeq,
            String userId,
            String userName,
            long resourceSeq,
            String fileName,
            String folderPath,
            Map<PiiType, Integer> counts,
            Integer firstPage,
            boolean truncated,
            Instant scannedAt) {}
}
