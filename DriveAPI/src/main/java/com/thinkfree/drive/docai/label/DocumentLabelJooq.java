package com.thinkfree.drive.docai.label;

import static com.thinkfree.drive.jooq.Tables.TB_DOCUMENT_INDEX;
import static com.thinkfree.drive.jooq.Tables.TB_MALWARE_SCAN;
import static com.thinkfree.drive.jooq.Tables.TB_RESOURCE;
import static com.thinkfree.drive.jooq.Tables.TB_USER;
import static org.jooq.impl.DSL.exists;
import static org.jooq.impl.DSL.notExists;
import static org.jooq.impl.DSL.selectOne;

import com.thinkfree.drive.jooq.tables.TbDocumentIndex;
import com.thinkfree.drive.jooq.tables.TbMalwareScan;
import com.thinkfree.drive.jooq.tables.TbResource;
import com.thinkfree.drive.jooq.tables.TbUser;
import com.thinkfree.drive.malware.model.MalwareScanStatus;
import org.jooq.Condition;
import org.jooq.Field;

/** 분류 조건 — 파일 하나의 표시와 검색 필터가 함께 쓴다. 요청자의 보기 권한은 호출부가 건다 */
public final class DocumentLabelJooq {

    static final TbDocumentIndex D = TB_DOCUMENT_INDEX.as("dl");
    private static final TbResource R = TB_RESOURCE.as("dl_r");
    private static final TbUser U = TB_USER.as("dl_u");
    private static final TbMalwareScan M = TB_MALWARE_SCAN.as("dl_m");

    private DocumentLabelJooq() {}

    /** 파일의 지금 내용에 필터에 맞는 분류가 붙어 있다 */
    public static Condition matches(DocumentLabelFilter filter, Field<Integer> userSeq, Field<Long> resourceSeq) {
        Condition labelled =
                D.USER_SEQ.eq(userSeq).and(D.RESOURCE_SEQ.eq(resourceSeq)).and(visible(filter.scope()));
        if (filter.type() != null) {
            labelled = labelled.and(D.DOCUMENT_TYPE.eq(filter.type().name()));
        }
        if (!filter.tags().isEmpty()) {
            labelled = labelled.and(
                    D.TAGS.contains(filter.tags().stream().map(Enum::name).toArray(String[]::new)));
        }
        return exists(selectOne().from(D).where(labelled));
    }

    /** {@link #D} 의 분류가 지금 내용의 것이고(옛 버전 아님), 이 테넌트의 파일이며, 악성코드로 막히지 않았다 */
    static Condition visible(DocumentLabelScope scope) {
        Condition current = exists(selectOne()
                .from(R)
                .join(U)
                .on(U.USER_SEQ.eq(R.USER_SEQ))
                .where(R.USER_SEQ.eq(D.USER_SEQ))
                .and(R.RESOURCE_SEQ.eq(D.RESOURCE_SEQ))
                .and(R.RESOURCE_SAVE_NAME.eq(D.LABEL_CONTENT_KEY))
                .and(U.TENANT_SEQ.eq(scope.tenantSeq())));
        var scan = selectOne().from(M).where(M.STORAGE_KEY.eq(D.LABEL_CONTENT_KEY));
        return current.and(
                scope.cleanOnly()
                        ? exists(scan.and(M.STATUS.eq(MalwareScanStatus.CLEAN)))
                        : notExists(scan.and(M.STATUS.eq(MalwareScanStatus.INFECTED))));
    }
}
