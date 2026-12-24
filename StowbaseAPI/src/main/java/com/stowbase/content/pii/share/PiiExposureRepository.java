package com.stowbase.content.pii.share;

import static com.stowbase.drive.share.repository.ShareTreeJooq.RESOURCE_RECURSIVE;
import static com.stowbase.drive.share.repository.ShareTreeJooq.col;
import static com.stowbase.drive.share.repository.ShareTreeJooq.resourceRecursive;
import static com.stowbase.drive.share.repository.ShareTreeJooq.rootByResource;
import static com.stowbase.jooq.Tables.TB_PII_SCAN;
import static com.stowbase.jooq.Tables.TB_RESOURCE;
import static com.stowbase.jooq.Tables.TB_SHARE;
import static com.stowbase.jooq.Tables.TB_SHARE_TARGET;
import static com.stowbase.jooq.Tables.TB_USER;
import static org.jooq.impl.DSL.currentInstant;
import static org.jooq.impl.DSL.exists;
import static org.jooq.impl.DSL.field;
import static org.jooq.impl.DSL.name;
import static org.jooq.impl.DSL.selectOne;
import static org.jooq.impl.DSL.table;

import com.stowbase.drive.resource.enums.ResourceType;
import com.stowbase.drive.resource.insight.PiiLevel;
import com.stowbase.drive.resource.insight.PiiType;
import com.stowbase.drive.share.enums.ShareType;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.impl.SQLDataType;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * 공유와 고위험(HIGH) 파일 사이의 노출을 두 방향으로 본다.
 * <ul>
 *   <li>{@link #findHighRisk}: 공유하려는 리소스(파일이면 자신, 폴더면 휴지통 밖 하위 파일 전부)의 지금 내용 중 HIGH 결과.
 *       파일과 폴더를 같은 재귀 한 번으로 본다 — 파일이면 재귀가 자신 한 행에서 끝난다</li>
 *   <li>{@link #findExposure}: 새로 HIGH가 된 파일이 이미 회사 밖으로 열린 공유(자신 또는 조상 폴더) 아래 있는지</li>
 * </ul>
 */
@Repository
@RequiredArgsConstructor
public class PiiExposureRepository {

    /** 폴더 아래 HIGH 파일이 아주 많아도 판정·안내에는 이만큼이면 된다 */
    static final int MAX_FILES = 1_000;

    private static final TypeReference<Map<PiiType, Integer>> COUNTS = new TypeReference<>() {};

    private final DSLContext dsl;
    private final JsonMapper jsonMapper;

    public List<HighRiskFile> findHighRisk(int ownerUserSeq, long resourceSeq) {
        var f = TB_RESOURCE.as("f");
        var s = TB_PII_SCAN;
        var tree = table(name(RESOURCE_RECURSIVE)).as("t");
        return dsl.withRecursive(rootByResource(ownerUserSeq, resourceSeq, false), resourceRecursive(true, false))
                .select(f.RESOURCE_SEQ, f.RESOURCE_NAME, s.COUNTS)
                .from(tree)
                .join(f)
                .on(f.USER_SEQ.eq(col("t", "user_seq", SQLDataType.INTEGER)))
                .and(f.RESOURCE_SEQ.eq(col("t", "node_seq", SQLDataType.BIGINT)))
                .join(s)
                .on(s.CONTENT_KEY.eq(f.RESOURCE_SAVE_NAME))
                .where(f.RESOURCE_TYPE.eq(ResourceType.FILE))
                .and(s.LEVEL.eq(PiiLevel.HIGH))
                .orderBy(f.RESOURCE_SEQ)
                .limit(MAX_FILES)
                .fetch(r -> new HighRiskFile(
                        r.value1(), r.value2(), jsonMapper.readValue(r.value3().data(), COUNTS)));
    }

    /**
     * 파일 자신과 휴지통 밖 조상 폴더에 걸린, 만료 전 공유 중 회사 밖으로 열린 것의 범위.
     * 조상 공유의 대상은 모두 합쳐져 하위 파일에 닿으므로(공유 권한과 같은 규칙) 하나라도 열려 있으면 노출이다.
     *
     * @return 노출이 없으면 빈 집합
     */
    public Set<PiiShareScope> findExposure(int ownerUserSeq, long resourceSeq, int ownerTenantSeq) {
        var share = TB_SHARE.as("s");
        var target = TB_SHARE_TARGET.as("st");
        var user = TB_USER.as("u");
        var tree = table(name(RESOURCE_RECURSIVE)).as("t");
        Field<Boolean> isPublic = share.SHARE_TYPE.eq(ShareType.PUBLIC_LINK);
        var external = exists(selectOne()
                .from(target)
                .join(user)
                .on(user.USER_SEQ.eq(target.USER_SEQ))
                .where(target.SHARED_BY_USER_SEQ.eq(ownerUserSeq))
                .and(target.SHARE_SEQ.eq(share.SHARE_SEQ))
                .and(user.TENANT_SEQ.ne(ownerTenantSeq)));
        Set<PiiShareScope> scopes = EnumSet.noneOf(PiiShareScope.class);
        dsl.withRecursive(rootByResource(ownerUserSeq, resourceSeq, false), resourceRecursive(false, false))
                .select(isPublic, field(external))
                .from(tree)
                .join(share)
                .on(share.USER_SEQ.eq(col("t", "user_seq", SQLDataType.INTEGER)))
                .and(share.RESOURCE_SEQ.eq(col("t", "node_seq", SQLDataType.BIGINT)))
                .where(share.EXPIRE_DATE.isNull().or(share.EXPIRE_DATE.gt(currentInstant())))
                .fetch()
                .forEach(r -> {
                    if (r.value1()) {
                        scopes.add(PiiShareScope.PUBLIC_LINK);
                    }
                    if (r.value2()) {
                        scopes.add(PiiShareScope.EXTERNAL_USERS);
                    }
                });
        return scopes;
    }

    public record HighRiskFile(long resourceSeq, String name, Map<PiiType, Integer> counts) {}
}
