package com.stowbase.drive.resource.global.repository;

import static com.stowbase.common.jooq.JooqConditions.eq;
import static com.stowbase.common.jooq.JooqConditions.present;
import static com.stowbase.drive.resource.repository.ResourceJooq.*;
import static com.stowbase.jooq.Tables.TB_RESOURCE;
import static com.stowbase.jooq.Tables.TB_SHARE;
import static com.stowbase.jooq.Tables.TB_SHARE_TARGET;
import static org.jooq.impl.DSL.*;

import com.stowbase.drive.partition.PartitionKey;
import com.stowbase.drive.resource.enums.ResourceType;
import com.stowbase.drive.resource.global.data.ResourceGlobalData;
import com.stowbase.drive.resource.query.ResourceListQuery;
import com.stowbase.drive.resource.repository.ResourceJooq;
import com.stowbase.jooq.tables.TbResource;
import com.stowbase.jooq.tables.TbShare;
import com.stowbase.jooq.tables.TbShareTarget;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.jooq.CommonTableExpression;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.Select;
import org.jooq.SortField;
import org.jooq.Table;
import org.jooq.impl.SQLDataType;
import org.springframework.stereotype.Repository;

/**
 * 전체 목록 — jOOQ(구 ResourceGlobalMapper.xml findAll, 10-30 작업 B P1 에서 JdbcClient → jOOQ).
 * <p>
 * CTE 순서 = resource_data(내 리소스 전부: user_seq·is_delete + 필터, 정렬·LIMIT) → shared_data(나를 대상으로 한 공유, 공유자 계정 노출 가능)
 * → shared_recursive(공유 리소스와 그 아래 폴더, is_delete 일치) → shared_scope(중첩 공유 중복은 depth 가 작은 1건) → shared_resource(그 리소스와 폴더 바로 아래 파일) → shared_final(같은 필터·정렬·LIMIT)
 * → resource_shared(UNION ALL) → 최종 정렬·LIMIT. 세 번의 정렬은 전부 SELECT 결과(파생 테이블 a)를 정렬하므로 OPEN 열람일은 {@code a.recent_update_date}.
 * shared_final 은 shared_resource 를 별칭 a 로 두고 내 리소스와 같은 조인·필터({@link ResourceJooq} — 별칭으로 렌더링)를 건다.
 * OPEN 커서의 열람 그룹 판정은 커서 리소스의 소유자를 찾아 뷰어의 tb_recent 를 본다({@link ResourceJooq#recentCursorRankByResource}). 검색어는 이름 부분 일치 — 대소문자를 가리지 않고 {@code %}·{@code _} 는 글자 그대로.
 */
@Repository
@RequiredArgsConstructor
public class DefaultResourceGlobalQueryRepository implements ResourceGlobalQueryRepository {

    /** resource-global-select — 뷰어의 별표·최근열람 조인 컬럼 포함, 정렬용 numeric/text part 까지. */
    private static final List<Field<?>> COLUMNS = List.of(
            A.RESOURCE_SEQ,
            A.USER_SEQ,
            A.OWNER_SEQ,
            OWNER_ID,
            OWNER_NAME,
            OWNER_STATUS,
            OWNER_TENANT_SEQ,
            OWNER_TENANT_NAME,
            A.RESOURCE_TYPE,
            A.RESOURCE_NAME,
            A.SIZE_BYTE,
            A.IS_LOCKED,
            A.EXT,
            IS_STARRED,
            STARRED_SEQ,
            REGISTER_USER_ID,
            REGISTER_USER_NAME,
            REGISTER_USER_STATUS,
            A.REGISTER_DATE,
            UPDATE_USER_ID,
            UPDATE_USER_NAME,
            UPDATE_USER_STATUS,
            A.UPDATE_DATE,
            RECENT_UPDATE_DATE,
            A.RESOURCE_NAME_NUMERIC_PART,
            A.RESOURCE_NAME_TEXT_PART);

    /** 파생 테이블 a 의 열람일 — 세 정렬의 OPEN 키. */
    private static final Field<Instant> A_RECENT_UPDATE_DATE =
            field(name("a", RECENT_UPDATE_DATE.getName()), RECENT_UPDATE_DATE.getDataType());

    private static final String WITHIN_TREE = "within_tree";

    /** 가장 가까운 공유가 보기를 허용하고 만료되지 않았는지 — shared_scope 는 depth 가 가장 작은 행만 남기므로 그 행의 값이 유효 권한이다 */
    private static final String VIEWABLE = "viewable";

    private final DSLContext dsl;

    @Override
    public List<ResourceGlobalData> findAll(ResourceListQuery q) {
        Integer userSeq = q.getUserSeq();
        Field<Integer> pageSize = val(q.getPage() == null ? null : q.getPage().getPageSize(), SQLDataType.INTEGER);
        Condition filter = baseWhere(q, recentCursorRankByResource(userSeq));
        if (present(q.getSearchKeyword())) {
            Condition keyword = A.RESOURCE_NAME.containsIgnoreCase(q.getSearchKeyword());
            if (q.getContentMatchSeqs() != null && !q.getContentMatchSeqs().isEmpty()) {
                keyword = keyword.or(A.RESOURCE_SEQ.in(q.getContentMatchSeqs())); // 본문 매치(문서 AI) — 권한·필터·정렬은 이 쿼리가 그대로
            }
            filter = filter.and(keyword);
        }
        boolean scoped = q.getWithin() != null && !q.getWithin().isEmpty();
        if (scoped) {
            filter = filter.and(row(A.USER_SEQ, A.RESOURCE_SEQ)
                    .in(select(
                                    field(name("w", "user_seq"), SQLDataType.INTEGER),
                                    field(name("w", "resource_seq"), SQLDataType.BIGINT))
                            .from(table(name(WITHIN_TREE)).as("w"))));
        }
        Condition sharedFilter = filter;
        if (q.getLabelCondition() != null) {
            filter = filter.and(q.getLabelCondition().matches(A.USER_SEQ, A.RESOURCE_SEQ));
            // 이름과 달리 분류는 내용에서 나온 값이다 — 보기가 막혔거나 만료된 공유의 파일이 필터에 걸리는 것으로 내용이 드러나지 않게 뺀다
            sharedFilter = filter.and(field(name(A.getName(), VIEWABLE), SQLDataType.BOOLEAN));
        }
        List<SortField<?>> order = orderBy(q.getSortBy(), q.getSortOrder(), A_RECENT_UPDATE_DATE);

        // resource_data: 내 리소스
        CommonTableExpression<?> resourceData = name("resource_data")
                .as(sorted(
                        viewerJoin(select(COLUMNS).from(A), userSeq)
                                .where(eq(A.USER_SEQ, userSeq))
                                .and(eq(A.IS_DELETE, q.getIsDelete()))
                                .and(filter),
                        order,
                        pageSize));

        // shared_data: 나를 대상으로 한 공유
        TbShareTarget st = TB_SHARE_TARGET.as("st");
        TbShare s = TB_SHARE.as("s");
        CommonTableExpression<?> sharedData = name("shared_data")
                .as(select(
                                s.RESOURCE_SEQ,
                                s.USER_SEQ,
                                field(st.CAN_VIEW
                                                .eq(true)
                                                .and(s.EXPIRE_DATE.isNull().or(s.EXPIRE_DATE.gt(currentInstant()))))
                                        .as(VIEWABLE))
                        .from(st)
                        .join(s)
                        .on(s.USER_SEQ.eq(st.SHARED_BY_USER_SEQ).and(st.SHARE_SEQ.eq(s.SHARE_SEQ)))
                        .where(eq(st.USER_SEQ, userSeq))
                        .and(visibleByActiveUser(st.SHARED_BY_USER_SEQ)));

        // shared_recursive: 공유 리소스와 그 아래 폴더(is_delete 일치), 깊이 — 파일은 펼치지 않는다(큰 공유 폴더에서 검색이 느려진다)
        TbResource r = TB_RESOURCE.as("r");
        Table<Record> sd = table(name("shared_data")).as("s");
        Table<Record> rb = table(name("shared_recursive")).as("b");
        CommonTableExpression<?> sharedRecursive = name("shared_recursive")
                .as(select(
                                r.RESOURCE_SEQ,
                                r.USER_SEQ,
                                inline(0).as("depth"),
                                field(name("s", VIEWABLE), SQLDataType.BOOLEAN))
                        .from(r)
                        .join(sd)
                        .on(isSame(r, "s"))
                        .where(eq(r.IS_DELETE, q.getIsDelete()))
                        .unionAll(select(
                                        A.RESOURCE_SEQ,
                                        A.USER_SEQ,
                                        field(name("b", "depth"), SQLDataType.INTEGER)
                                                .plus(inline(1)),
                                        field(name("b", VIEWABLE), SQLDataType.BOOLEAN))
                                .from(A)
                                .join(rb)
                                .on(isChildOf(A, "b"))
                                .where(eq(A.IS_DELETE, q.getIsDelete()))
                                .and(A.RESOURCE_TYPE.eq(inline(ResourceType.FOLDER, A.RESOURCE_TYPE)))));

        // shared_scope: 중첩 공유로 같은 리소스가 여러 번 나오면 depth 가 작은 1건
        Table<Record> sr = table(name("shared_recursive")).as("sr");
        Table<?> sharedOrdered = select(
                        sr.asterisk(),
                        rowNumber()
                                .over(partitionBy(field(name("sr", "resource_seq")))
                                        .orderBy(field(name("sr", "depth"))))
                                .as("rn"))
                .from(sr)
                .asTable("shared_ordered");
        CommonTableExpression<?> sharedScope = name("shared_scope")
                .as(select(asterisk())
                        .from(sharedOrdered)
                        .where(field(name("rn"), SQLDataType.INTEGER).eq(inline(1))));

        // shared_resource: 공유 리소스·폴더 자신 + 그 폴더 바로 아래 파일. 직접 공유된 파일은 자기 공유가 더 가까우므로 앞쪽에만 넣는다
        Table<Record> sc = table(name("shared_scope")).as("sc");
        CommonTableExpression<?> sharedResource = name("shared_resource")
                .as(select(sharedColumns(r))
                        .from(r)
                        .join(sc)
                        .on(isSame(r, "sc"))
                        .unionAll(select(sharedColumns(r))
                                .from(r)
                                .join(sc)
                                .on(isChildOf(r, "sc"))
                                .where(eq(r.IS_DELETE, q.getIsDelete()))
                                .and(r.RESOURCE_TYPE.eq(inline(ResourceType.FILE, r.RESOURCE_TYPE)))
                                .and(notExists(selectOne().from(sd).where(isSame(r, "s"))))));

        // shared_final: 공유받은 리소스에 같은 조인·필터·정렬·LIMIT
        CommonTableExpression<?> sharedFinal = name("shared_final")
                .as(sorted(
                        viewerJoin(
                                        select(COLUMNS)
                                                .from(table(name("shared_resource"))
                                                        .as(A.getName())),
                                        userSeq)
                                .where(sharedFilter),
                        order,
                        pageSize));

        CommonTableExpression<?> resourceShared = name("resource_shared")
                .as(select(asterisk())
                        .from(table(name("resource_data")))
                        .unionAll(select(asterisk()).from(table(name("shared_final")))));

        Table<Record> a = table(name("resource_shared")).as("a");
        List<Field<?>> out = COLUMNS.stream()
                .<Field<?>>map(f -> field(name("a", f.getName()), f.getDataType()))
                .toList();
        List<CommonTableExpression<?>> ctes = new ArrayList<>();
        if (scoped) {
            ctes.add(withinTree(q.getWithin(), q.getIsDelete()));
        }
        ctes.addAll(List.of(
                resourceData, sharedData, sharedRecursive, sharedScope, sharedResource, sharedFinal, resourceShared));
        return dsl.withRecursive(ctes.toArray(CommonTableExpression[]::new))
                .select(out)
                .from(a)
                .orderBy(order)
                .limit(pageSize)
                .fetch(rec -> ResourceGlobalData.builder()
                        .resourceSeq(rec.get(out(out, A.RESOURCE_SEQ)))
                        .userSeq(rec.get(out(out, A.USER_SEQ)))
                        .ownerSeq(rec.get(out(out, A.OWNER_SEQ)))
                        .ownerId(rec.get(out(out, OWNER_ID)))
                        .ownerName(rec.get(out(out, OWNER_NAME)))
                        .ownerStatus(rec.get(out(out, OWNER_STATUS)))
                        .ownerTenantSeq(rec.get(out(out, OWNER_TENANT_SEQ)))
                        .ownerTenantName(rec.get(out(out, OWNER_TENANT_NAME)))
                        .resourceType(rec.get(out(out, A.RESOURCE_TYPE)))
                        .resourceName(rec.get(out(out, A.RESOURCE_NAME)))
                        .ext(rec.get(out(out, A.EXT)))
                        .sizeByte(rec.get(out(out, A.SIZE_BYTE)))
                        .isLocked(Boolean.TRUE.equals(rec.get(out(out, A.IS_LOCKED))))
                        .isStarred(Boolean.TRUE.equals(rec.get(out(out, IS_STARRED))))
                        .starredSeq(rec.get(out(out, STARRED_SEQ)))
                        .registerUserId(rec.get(out(out, REGISTER_USER_ID)))
                        .registerUserName(rec.get(out(out, REGISTER_USER_NAME)))
                        .registerUserStatus(rec.get(out(out, REGISTER_USER_STATUS)))
                        .registerDate(rec.get(out(out, A.REGISTER_DATE)))
                        .updateUserId(rec.get(out(out, UPDATE_USER_ID)))
                        .updateUserName(rec.get(out(out, UPDATE_USER_NAME)))
                        .updateUserStatus(rec.get(out(out, UPDATE_USER_STATUS)))
                        .updateDate(rec.get(out(out, A.UPDATE_DATE)))
                        .recentUpdateDate(rec.get(out(out, RECENT_UPDATE_DATE)))
                        .build());
    }

    /** 리소스가 CTE {@code alias} 의 그 리소스인지 */
    private static Condition isSame(TbResource resource, String alias) {
        return resource.USER_SEQ
                .eq(field(name(alias, "user_seq"), SQLDataType.INTEGER))
                .and(resource.RESOURCE_SEQ.eq(field(name(alias, "resource_seq"), SQLDataType.BIGINT)));
    }

    /** 리소스가 CTE {@code alias} 의 폴더 바로 아래에 있는지 */
    private static Condition isChildOf(TbResource resource, String alias) {
        return resource.USER_SEQ
                .eq(field(name(alias, "user_seq"), SQLDataType.INTEGER))
                .and(resource.PARENT_FOLDER_SEQ.eq(field(name(alias, "resource_seq"), SQLDataType.BIGINT)));
    }

    /** shared_resource 의 컬럼 — shared_final(viewerJoin·필터·정렬)이 별칭 a 로 읽는 것 전부 + 유효 보기 권한 */
    private static List<Field<?>> sharedColumns(TbResource r) {
        return List.of(
                r.RESOURCE_SEQ,
                r.USER_SEQ,
                r.OWNER_SEQ,
                r.PARENT_FOLDER_SEQ,
                r.RESOURCE_NAME,
                r.RESOURCE_TYPE,
                r.EXT,
                r.SIZE_BYTE,
                r.IS_LOCKED,
                r.REGISTER_USER_SEQ,
                r.UPDATE_USER_SEQ,
                r.REGISTER_DATE,
                r.UPDATE_DATE,
                r.RESOURCE_NAME_NUMERIC_PART,
                r.RESOURCE_NAME_TEXT_PART,
                field(name("sc", VIEWABLE), SQLDataType.BOOLEAN));
    }

    /** {@code SELECT * FROM (조인 SELECT) a ORDER BY … FETCH FIRST n} — 구 SQL 처럼 SELECT 결과(파생 테이블 a)를 정렬한다. */
    private static Select<Record> sorted(Select<?> inner, List<SortField<?>> order, Field<Integer> pageSize) {
        return select(asterisk())
                .from(inner.asTable(A.getName()))
                .orderBy(order)
                .limit(pageSize);
    }

    /** 바깥 SELECT 의 같은 이름 컬럼(조회 컬럼 상수 → 파생 테이블 a 의 컬럼). */
    @SuppressWarnings("unchecked")
    private static <T> Field<T> out(List<Field<?>> out, Field<T> column) {
        return (Field<T>) out.get(COLUMNS.indexOf(column));
    }

    /**
     * within_tree: 범위 리소스와 그 하위 전체(is_delete 일치) — AI 어시스턴트 대화 범위. 소유자가 다른 범위(공유 받은 폴더)도 같은 방식으로 내려간다.
     * 권한은 이 CTE 가 아니라 본 쿼리(내 리소스 ∪ 나에게 공유된 하위)가 거른다 — 여기는 "어디 안에서" 만 정한다.
     */
    private static CommonTableExpression<?> withinTree(Set<PartitionKey> within, Boolean isDelete) {
        TbResource root = TB_RESOURCE.as("wr");
        TbResource child = TB_RESOURCE.as("wc");
        Table<Record> parent = table(name(WITHIN_TREE)).as("wp");
        Condition roots = or(within.stream()
                .map(k -> root.USER_SEQ.eq(k.sharedByUserSeq()).and(root.RESOURCE_SEQ.eq(k.resourceSeq())))
                .toList());
        return name(WITHIN_TREE)
                .fields("user_seq", "resource_seq")
                .as(select(root.USER_SEQ, root.RESOURCE_SEQ)
                        .from(root)
                        .where(roots)
                        .and(eq(root.IS_DELETE, isDelete))
                        .unionAll(select(child.USER_SEQ, child.RESOURCE_SEQ)
                                .from(child)
                                .join(parent)
                                .on(child.USER_SEQ
                                        .eq(field(name("wp", "user_seq"), SQLDataType.INTEGER))
                                        .and(child.PARENT_FOLDER_SEQ.eq(
                                                field(name("wp", "resource_seq"), SQLDataType.BIGINT))))
                                .where(eq(child.IS_DELETE, isDelete))));
    }
}
