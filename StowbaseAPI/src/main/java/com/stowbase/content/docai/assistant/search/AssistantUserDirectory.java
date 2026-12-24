package com.stowbase.content.docai.assistant.search;

import static com.stowbase.jooq.Tables.TB_USER;

import com.stowbase.common.util.SqlUtil;
import com.stowbase.content.docai.assistant.search.FileSearchCriteria.Owner;
import com.stowbase.identity.user.enums.UserStatus;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/**
 * 소유자 이름 → 사용자 — 같은 테넌트의 표시 가능한 계정(ACTIVE·INACTIVE)만. 공유 대화상자의 사용자 검색과 같은 범위다.
 * 테넌트가 없는 계정(tenant_seq NULL)은 테넌트 없는 계정끼리만 본다.
 */
@Repository
@RequiredArgsConstructor
public class AssistantUserDirectory {

    private final DSLContext dsl;

    /** 이름·ID 가 그대로 같은 사용자, 없으면 이름에 들어 있거나 ID 가 그것으로 시작하는 사용자 — 이름 순 limit 명 */
    public List<Owner> findByName(Integer tenantSeq, String query, int limit) {
        List<Owner> exact = find(TB_USER.USER_NAME.eq(query).or(TB_USER.USER_ID.eq(query)), tenantSeq, limit);
        if (!exact.isEmpty()) {
            return exact;
        }
        String escaped = SqlUtil.escape(query);
        return find(
                TB_USER.USER_NAME.like("%" + escaped + "%").or(TB_USER.USER_ID.like(escaped + "%")), tenantSeq, limit);
    }

    public List<Owner> findByUserIds(Integer tenantSeq, Collection<String> userIds) {
        return userIds.isEmpty() ? List.of() : find(TB_USER.USER_ID.in(userIds), tenantSeq, userIds.size());
    }

    public Optional<Owner> find(int userSeq) {
        return dsl.select(TB_USER.USER_ID, TB_USER.USER_NAME)
                .from(TB_USER)
                .where(TB_USER.USER_SEQ.eq(userSeq))
                .fetchOptional(r -> new Owner(r.value1(), r.value2()));
    }

    private List<Owner> find(Condition match, Integer tenantSeq, int limit) {
        return dsl.select(TB_USER.USER_ID, TB_USER.USER_NAME)
                .from(TB_USER)
                .where(match)
                .and(DSL.coalesce(TB_USER.TENANT_SEQ, 0).eq(tenantSeq == null ? 0 : tenantSeq))
                .and(TB_USER.STATUS.in(UserStatus.ACTIVE, UserStatus.INACTIVE))
                .orderBy(TB_USER.USER_NAME, TB_USER.USER_ID)
                .limit(limit)
                .fetch(r -> new Owner(r.value1(), r.value2()));
    }
}
