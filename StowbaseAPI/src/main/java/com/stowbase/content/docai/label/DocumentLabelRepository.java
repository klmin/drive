package com.stowbase.content.docai.label;

import static com.stowbase.content.docai.label.DocumentLabelJooq.D;
import static com.stowbase.jooq.Tables.TB_DOCUMENT_INDEX;

import com.stowbase.content.docai.model.DocumentIndexStatus;
import com.stowbase.drive.partition.PartitionKey;
import com.stowbase.drive.resource.insight.DocumentLabels;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

/**
 * 분류 값(tb_document_index 의 document_type·tags·label_*). 소유자 이동·영구 삭제는 행째 따라간다.
 * 행의 content_key 는 추출기가 바꾸므로 분류한 내용의 key 를 따로 두고 견준다 — 롤링 배포 중 이 열을 모르는 옛 추출기가 써도 옛 분류가 새 내용에 붙지 않는다.
 */
@Repository
@RequiredArgsConstructor
public class DocumentLabelRepository {

    private final DSLContext dsl;

    /** 이 내용을 이 판으로 이미 분류했나 — 고른 값이 없던 문서도 다시 하지 않는다 */
    public boolean isLabelled(int userSeq, long resourceSeq, String contentKey, String version) {
        var i = TB_DOCUMENT_INDEX;
        return dsl.fetchExists(
                i,
                i.USER_SEQ
                        .eq(userSeq)
                        .and(i.RESOURCE_SEQ.eq(resourceSeq))
                        .and(i.LABEL_CONTENT_KEY.eq(contentKey))
                        .and(i.LABEL_VERSION.eq(version)));
    }

    /** @return 그 사이 내용이 바뀌었거나 같은 내용의 본문을 다시 만들었으면(textFormat 이 다름) 저장하지 않고 false */
    public boolean save(
            int userSeq, long resourceSeq, String contentKey, int textFormat, DocumentLabels labels, String version) {
        var i = TB_DOCUMENT_INDEX;
        return dsl.update(i)
                        .set(
                                i.DOCUMENT_TYPE,
                                labels.type() == null ? null : labels.type().name())
                        .set(i.TAGS, labels.tags().stream().map(Enum::name).toArray(String[]::new))
                        .set(i.LABEL_CONTENT_KEY, contentKey)
                        .set(i.LABEL_VERSION, version)
                        .where(i.USER_SEQ.eq(userSeq).and(i.RESOURCE_SEQ.eq(resourceSeq)))
                        .and(i.CONTENT_KEY.eq(contentKey))
                        .and(i.TEXT_FORMAT.eq(textFormat))
                        .and(i.STATUS.in(DocumentIndexStatus.HAS_CHUNKS))
                        .execute()
                == 1;
    }

    /** 추출한 내용에 분류가 없는 파일 — 분류 전이거나 앞 내용의 분류만 있다 */
    Set<Long> findUnlabelled(int userSeq, Collection<Long> resourceSeqs) {
        var i = TB_DOCUMENT_INDEX;
        return dsl.select(i.RESOURCE_SEQ)
                .from(i)
                .where(i.USER_SEQ.eq(userSeq).and(i.RESOURCE_SEQ.in(resourceSeqs)))
                .and(i.LABEL_CONTENT_KEY.isDistinctFrom(i.CONTENT_KEY))
                .fetchSet(i.RESOURCE_SEQ);
    }

    /** 파일의 지금 내용에 붙은 분류 — 보기 권한은 호출부가 이미 확인했다 */
    Optional<DocumentLabels> findCurrent(PartitionKey file, DocumentLabelScope scope) {
        return dsl.select(D.DOCUMENT_TYPE, D.TAGS)
                .from(D)
                .where(D.USER_SEQ.eq(file.sharedByUserSeq()).and(D.RESOURCE_SEQ.eq(file.resourceSeq())))
                .and(DocumentLabelJooq.visible(scope))
                .fetchOptional(r -> DocumentLabels.of(r.value1(), r.value2() == null ? null : List.of(r.value2())))
                .filter(labels -> !labels.isEmpty());
    }
}
