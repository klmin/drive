package com.stowbase.content.docai.repository;

import com.stowbase.content.docai.extract.DocumentChunk;
import com.stowbase.content.docai.extract.ExtractedText;
import com.stowbase.content.docai.model.DocumentIndexState;
import com.stowbase.content.docai.model.DocumentIndexStatus;
import com.stowbase.content.docai.source.DocumentSource;
import com.stowbase.content.docai.summary.DocumentSummary;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** 문서 AI 원본 테이블(tb_document_index·chunk·summary) — 모든 쓰기는 호출부 트랜잭션, 모든 조건에 user_seq(파티션 키) */
public interface DocumentRepository {

    Optional<DocumentIndexState> findIndex(int userSeq, long resourceSeq);

    /** {@link #findIndex} 와 같고, 트랜잭션이 끝날 때까지 행을 잠근다 */
    Optional<DocumentIndexState> lockIndex(int userSeq, long resourceSeq);

    /** 추출 결과 반영 — 이전 청크를 지우고 새 청크를 넣고 상태를 EXTRACTED 로 */
    void saveExtracted(DocumentSource source, List<DocumentChunk> chunks, ExtractedText text, int attempt);

    /**
     * 일부만 읽힌 PDF 를 읽은 만큼 저장하고 OCR 대기열에 넣는다. 본문이라 할 것이 없으면(unreadable) PENDING 으로 두어
     * 검색·요약에 쓰지 않고, 있으면 읽을 쪽만 적어 두고 일반 문서처럼 쓴다. 있던 요약은 지운다.
     * 한 판 낮게 적어, OCR 이 끝나 지금 판이 되면 민감정보를 다시 검사하게 한다
     */
    void savePartial(DocumentSource source, List<DocumentChunk> chunks, ExtractedText text);

    /**
     * OCR 로 더 얻은 글자가 없어 {@link #savePartial} 로 저장해 둔 본문으로 끝낸다
     *
     * @param truncated 읽지 못한 글자가 남아 있을 수 있는지
     */
    void settlePartial(int userSeq, long resourceSeq, boolean truncated);

    /** 일부만 보고 만든 요약을 지우고 분류를 다시 하게 한다 — 같은 내용에서 글자를 더 읽었을 때 */
    void discardDerived(DocumentSource source);

    /**
     * 읽힌 글자가 없는 파일을 OCR 대기열에 넣는다 — 이전 청크는 지운다
     *
     * @param pages 읽을 쪽(1부터). 비어 있으면 모든 쪽
     */
    void requestOcr(DocumentSource source, List<Integer> pages);

    /** 다시 추출하지 못해 옛 본문을 그대로 쓴다 — 백필마다 되풀이하지 않게 지금 판으로 표시한다 */
    void keepText(int userSeq, long resourceSeq);

    /** 본문이 없는 상태(FAILED·UNSUPPORTED·TOO_LARGE) 반영 — 이전 청크는 지운다(옛 내용으로 답하지 않게) */
    void saveUnavailable(DocumentSource source, DocumentIndexStatus status, String failReason, int attempt);

    /** 줄 끝 표시({@link ExtractedText#LINE_END})는 공백으로 바꿔 준다 */
    default List<DocumentChunk> findChunks(int userSeq, long resourceSeq, int versionNumber) {
        return findRawChunks(userSeq, resourceSeq, versionNumber).stream()
                .map(DocumentChunk::withoutLineEnds)
                .toList();
    }

    /** 저장한 그대로 — 줄 끝 표시가 남아 있다 */
    List<DocumentChunk> findRawChunks(int userSeq, long resourceSeq, int versionNumber);

    /** 색인 완료 — 그 사이 내용이 바뀌지 않았을 때(content_key 같음)만. 반영 행 수 */
    int markIndexed(int userSeq, long resourceSeq, String contentKey, String embeddingModel);

    /** 그 버전의 요약 — 내용이 바뀌었는지는 호출부가 content_key 로 본다 */
    Optional<DocumentSummary> findSummary(int userSeq, long resourceSeq, int versionNumber);

    /** 요약 저장 — 같은 버전 행이 있으면 덮는다(덮어쓰기 업로드는 버전 번호가 그대로라 내용 key 로 갈아 끼운다) */
    void saveSummary(DocumentSummary summary);

    /** 사용자의 테넌트 — 단일 테넌트 설치면 null */
    Integer findTenantSeq(int userSeq);

    /** 요청자에게 보기 권한으로 공유된(만료 전) 리소스 — 질의 시점 권한 필터(설계 §4-3)의 S. 폴더면 하위 전체가 대상 */
    Set<Long> findSharedRoots(int requestUserSeq);

    /** 영구 삭제 — 상태·청크·요약 */
    void deleteAll(int userSeq, Collection<Long> resourceSeqs);

    void deleteAllOfUser(int userSeq);

    /** 소유자가 바뀐 이동 — 행을 새 소유자 파티션으로 */
    void changeOwner(int fromUserSeq, int toUserSeq, Collection<Long> resourceSeqs);

    Map<DocumentIndexStatus, Long> countByStatus();

    Map<DocumentIndexStatus, Long> countByStatusOfTenant(Integer tenantSeq);
}
