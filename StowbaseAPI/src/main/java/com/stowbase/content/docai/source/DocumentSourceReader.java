package com.stowbase.content.docai.source;

import static com.stowbase.jooq.Tables.TB_RESOURCE;
import static com.stowbase.jooq.Tables.TB_USER;

import com.stowbase.common.constants.StowbaseConstants;
import com.stowbase.drive.resource.enums.ResourceType;
import com.stowbase.jooq.tables.TbResource;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jooq.DSLContext;
import org.jooq.Record;
import org.springframework.stereotype.Repository;

/**
 * 문서 AI 가 읽는 리소스 현재 상태(jOOQ, 읽기 전용). 모든 조회가 user_seq(파티션 키)로 범위를 좁힌다.
 * 상위 경로는 부모 폴더의 full_path_seq("3/7/") — 파일은 자기 full_path_seq 가 없고, 폴더도 부모 것과 같은 규칙으로 쓴다.
 */
@Repository
@RequiredArgsConstructor
public class DocumentSourceReader {

    private static final TbResource PARENT = TB_RESOURCE.as("parent");

    private final DSLContext dsl;

    public Optional<DocumentSource> find(int userSeq, long resourceSeq) {
        return dsl.select(
                        TB_RESOURCE.USER_SEQ,
                        TB_RESOURCE.RESOURCE_SEQ,
                        TB_USER.TENANT_SEQ,
                        TB_RESOURCE.RESOURCE_TYPE,
                        TB_RESOURCE.RESOURCE_NAME,
                        TB_RESOURCE.EXT,
                        TB_RESOURCE.CONTENT_TYPE,
                        TB_RESOURCE.SIZE_BYTE,
                        TB_RESOURCE.RESOURCE_SAVE_NAME,
                        TB_RESOURCE.CURRENT_VERSION_NUMBER,
                        TB_RESOURCE.IS_DELETE,
                        PARENT.FULL_PATH_SEQ,
                        TB_RESOURCE.UPDATE_DATE,
                        TB_RESOURCE.REGISTER_DATE)
                .from(TB_RESOURCE)
                .join(TB_USER)
                .on(TB_USER.USER_SEQ.eq(TB_RESOURCE.USER_SEQ))
                .leftJoin(PARENT)
                .on(PARENT.USER_SEQ.eq(TB_RESOURCE.USER_SEQ).and(PARENT.RESOURCE_SEQ.eq(TB_RESOURCE.PARENT_FOLDER_SEQ)))
                .where(TB_RESOURCE.USER_SEQ.eq(userSeq))
                .and(TB_RESOURCE.RESOURCE_SEQ.eq(resourceSeq))
                .fetchOptional(DocumentSourceReader::toSource);
    }

    /** 폴더 아래(하위 폴더 포함) 파일 — deleted 로 휴지통 여부를 고른다 */
    public List<Long> findFileSeqsUnder(int userSeq, String folderFullPathSeq, boolean deleted) {
        return dsl.select(TB_RESOURCE.RESOURCE_SEQ)
                .from(TB_RESOURCE)
                .join(PARENT)
                .on(PARENT.USER_SEQ.eq(TB_RESOURCE.USER_SEQ).and(PARENT.RESOURCE_SEQ.eq(TB_RESOURCE.PARENT_FOLDER_SEQ)))
                .where(TB_RESOURCE.USER_SEQ.eq(userSeq))
                .and(TB_RESOURCE.RESOURCE_TYPE.eq(ResourceType.FILE))
                .and(TB_RESOURCE.IS_DELETE.eq(deleted))
                .and(PARENT.FULL_PATH_SEQ.startsWith(folderFullPathSeq))
                .orderBy(TB_RESOURCE.RESOURCE_SEQ)
                .fetch(TB_RESOURCE.RESOURCE_SEQ);
    }

    /** 폴더 자기 full_path_seq — 하위 조회 기준 */
    public Optional<String> findFolderPath(int userSeq, long folderSeq) {
        return dsl.select(TB_RESOURCE.FULL_PATH_SEQ)
                .from(TB_RESOURCE)
                .where(TB_RESOURCE.USER_SEQ.eq(userSeq))
                .and(TB_RESOURCE.RESOURCE_SEQ.eq(folderSeq))
                .and(TB_RESOURCE.RESOURCE_TYPE.eq(ResourceType.FOLDER))
                .fetchOptional(TB_RESOURCE.FULL_PATH_SEQ);
    }

    /**
     * 테넌트의 살아 있는 파일 — (user_seq, resource_seq) 키셋 페이지(백필).
     *
     * @param after 직전 페이지 마지막(첫 페이지는 null)
     */
    public List<FileRef> findLiveFilesOfTenant(Integer tenantSeq, FileRef after, int limit) {
        var tenantCondition = tenantSeq == null ? TB_USER.TENANT_SEQ.isNull() : TB_USER.TENANT_SEQ.eq(tenantSeq);
        var query = dsl.select(TB_RESOURCE.USER_SEQ, TB_RESOURCE.RESOURCE_SEQ)
                .from(TB_RESOURCE)
                .join(TB_USER)
                .on(TB_USER.USER_SEQ.eq(TB_RESOURCE.USER_SEQ))
                .where(tenantCondition)
                .and(TB_RESOURCE.RESOURCE_TYPE.eq(ResourceType.FILE))
                .and(TB_RESOURCE.IS_DELETE.isFalse());
        if (after != null) {
            query = query.and(org.jooq
                    .impl
                    .DSL
                    .row(TB_RESOURCE.USER_SEQ, TB_RESOURCE.RESOURCE_SEQ)
                    .gt(after.userSeq(), after.resourceSeq()));
        }
        return query.orderBy(TB_RESOURCE.USER_SEQ, TB_RESOURCE.RESOURCE_SEQ)
                .limit(limit)
                .fetch(r -> new FileRef(r.value1(), r.value2()));
    }

    private static DocumentSource toSource(Record r) {
        var updated = r.get(TB_RESOURCE.UPDATE_DATE);
        Long size = r.get(TB_RESOURCE.SIZE_BYTE);
        return new DocumentSource(
                r.get(TB_RESOURCE.USER_SEQ),
                r.get(TB_RESOURCE.RESOURCE_SEQ),
                r.get(TB_USER.TENANT_SEQ),
                r.get(TB_RESOURCE.RESOURCE_TYPE),
                r.get(TB_RESOURCE.RESOURCE_NAME),
                r.get(TB_RESOURCE.EXT),
                r.get(TB_RESOURCE.CONTENT_TYPE),
                size == null ? 0L : size,
                r.get(TB_RESOURCE.RESOURCE_SAVE_NAME),
                r.get(TB_RESOURCE.CURRENT_VERSION_NUMBER),
                Boolean.TRUE.equals(r.get(TB_RESOURCE.IS_DELETE)),
                parsePath(r.get(PARENT.FULL_PATH_SEQ)),
                updated != null ? updated : r.get(TB_RESOURCE.REGISTER_DATE));
    }

    /** "3/7/" → [3, 7] */
    static List<Long> parsePath(String fullPathSeq) {
        if (fullPathSeq == null || fullPathSeq.isBlank()) {
            return List.of();
        }
        return Arrays.stream(fullPathSeq.split(StowbaseConstants.PATH_SEPARATOR))
                .filter(s -> !s.isBlank())
                .map(Long::valueOf)
                .toList();
    }
}
