package com.thinkfree.drive.pii.share;

import com.thinkfree.drive.pii.detect.PiiLevel;
import com.thinkfree.drive.pii.detect.PiiType;
import com.thinkfree.drive.resource.enums.ResourceType;
import lombok.RequiredArgsConstructor;
import org.jooq.DSLContext;
import org.jooq.impl.SQLDataType;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;

import static com.thinkfree.drive.jooq.Tables.TB_PII_SCAN;
import static com.thinkfree.drive.jooq.Tables.TB_RESOURCE;
import static com.thinkfree.drive.share.repository.ShareTreeJooq.RESOURCE_RECURSIVE;
import static com.thinkfree.drive.share.repository.ShareTreeJooq.col;
import static com.thinkfree.drive.share.repository.ShareTreeJooq.resourceRecursive;
import static com.thinkfree.drive.share.repository.ShareTreeJooq.rootByResource;
import static org.jooq.impl.DSL.name;
import static org.jooq.impl.DSL.table;

/**
 * 공유하려는 리소스(파일이면 자신, 폴더면 휴지통 밖 하위 파일 전부)의 지금 내용 중 고위험(HIGH) 결과.
 * 파일과 폴더를 같은 재귀 한 번으로 본다 — 파일이면 재귀가 자신 한 행에서 끝난다.
 */
@Repository
@RequiredArgsConstructor
public class PiiExposureRepository {

    /** 폴더 아래 HIGH 파일이 아주 많아도 판정·안내에는 이만큼이면 된다 */
    static final int MAX_FILES = 1_000;

    private static final TypeReference<Map<PiiType, Integer>> COUNTS = new TypeReference<>() { };

    private final DSLContext dsl;
    private final JsonMapper jsonMapper;

    public List<HighRiskFile> findHighRisk(int ownerUserSeq, long resourceSeq) {
        var f = TB_RESOURCE.as("f");
        var s = TB_PII_SCAN;
        var tree = table(name(RESOURCE_RECURSIVE)).as("t");
        return dsl.withRecursive(rootByResource(ownerUserSeq, resourceSeq, false), resourceRecursive(true, false))
                  .select(f.RESOURCE_SEQ, f.RESOURCE_NAME, s.COUNTS)
                  .from(tree)
                  .join(f).on(f.USER_SEQ.eq(col("t", "user_seq", SQLDataType.INTEGER)))
                          .and(f.RESOURCE_SEQ.eq(col("t", "node_seq", SQLDataType.BIGINT)))
                  .join(s).on(s.CONTENT_KEY.eq(f.RESOURCE_SAVE_NAME))
                  .where(f.RESOURCE_TYPE.eq(ResourceType.FILE))
                  .and(s.LEVEL.eq(PiiLevel.HIGH))
                  .orderBy(f.RESOURCE_SEQ)
                  .limit(MAX_FILES)
                  .fetch(r -> new HighRiskFile(r.value1(), r.value2(), jsonMapper.readValue(r.value3().data(), COUNTS)));
    }

    public record HighRiskFile(long resourceSeq, String name, Map<PiiType, Integer> counts) {
    }
}
