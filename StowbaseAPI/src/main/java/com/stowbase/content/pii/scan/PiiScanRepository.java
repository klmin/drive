package com.stowbase.content.pii.scan;

import static com.stowbase.jooq.Tables.TB_PII_SCAN;

import com.stowbase.drive.resource.insight.PiiType;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import lombok.RequiredArgsConstructor;
import org.jooq.DSLContext;
import org.jooq.JSONB;
import org.jooq.Record;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Repository
@RequiredArgsConstructor
public class PiiScanRepository {

    private static final TypeReference<Map<PiiType, Integer>> COUNTS = new TypeReference<>() {};

    private final DSLContext dsl;
    private final JsonMapper jsonMapper;

    public Optional<PiiScan> find(String contentKey) {
        return dsl.selectFrom(TB_PII_SCAN)
                .where(TB_PII_SCAN.CONTENT_KEY.eq(contentKey))
                .fetchOptional(this::toScan);
    }

    /** 같은 내용(key)은 마지막 결과로 덮는다 */
    public void save(PiiScan scan) {
        var s = TB_PII_SCAN;
        JSONB counts = JSONB.valueOf(jsonMapper.writeValueAsString(new TreeMap<>(scan.counts()))); // 유형 선언 순
        dsl.insertInto(s)
                .set(s.CONTENT_KEY, scan.contentKey())
                .set(s.USER_SEQ, scan.userSeq())
                .set(s.RESOURCE_SEQ, scan.resourceSeq())
                .set(s.LEVEL, scan.level())
                .set(s.COUNTS, counts)
                .set(s.FIRST_PAGE, scan.firstPage())
                .set(s.TRUNCATED, scan.truncated())
                .set(s.DETECTOR_VERSION, scan.detectorVersion())
                .set(s.SCANNED_DATE, scan.scannedAt())
                .onConflict(s.CONTENT_KEY)
                .doUpdate()
                .set(s.USER_SEQ, scan.userSeq())
                .set(s.RESOURCE_SEQ, scan.resourceSeq())
                .set(s.LEVEL, scan.level())
                .set(s.COUNTS, counts)
                .set(s.FIRST_PAGE, scan.firstPage())
                .set(s.TRUNCATED, scan.truncated())
                .set(s.DETECTOR_VERSION, scan.detectorVersion())
                .set(s.SCANNED_DATE, scan.scannedAt())
                .execute();
    }

    private PiiScan toScan(Record r) {
        var s = TB_PII_SCAN;
        Map<PiiType, Integer> counts = jsonMapper.readValue(r.get(s.COUNTS).data(), COUNTS);
        return new PiiScan(
                r.get(s.CONTENT_KEY),
                r.get(s.USER_SEQ),
                r.get(s.RESOURCE_SEQ),
                r.get(s.LEVEL),
                counts,
                r.get(s.FIRST_PAGE),
                r.get(s.TRUNCATED),
                r.get(s.DETECTOR_VERSION),
                r.get(s.SCANNED_DATE));
    }
}
