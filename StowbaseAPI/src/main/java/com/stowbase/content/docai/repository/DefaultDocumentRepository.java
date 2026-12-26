package com.stowbase.content.docai.repository;

import static com.stowbase.jooq.Tables.TB_DOCUMENT_CHUNK;
import static com.stowbase.jooq.Tables.TB_DOCUMENT_INDEX;
import static com.stowbase.jooq.Tables.TB_DOCUMENT_SUMMARY;
import static com.stowbase.jooq.Tables.TB_OCR_TURN;
import static com.stowbase.jooq.Tables.TB_SHARE;
import static com.stowbase.jooq.Tables.TB_SHARE_TARGET;
import static com.stowbase.jooq.Tables.TB_USER;

import com.stowbase.common.jooq.JooqBatches;
import com.stowbase.content.docai.extract.DocumentChunk;
import com.stowbase.content.docai.extract.ExtractedText;
import com.stowbase.content.docai.model.DocumentIndexState;
import com.stowbase.content.docai.model.DocumentIndexStatus;
import com.stowbase.content.docai.source.DocumentSource;
import com.stowbase.content.docai.summary.DocumentSummary;
import com.stowbase.jooq.tables.records.TbDocumentIndexRecord;
import java.time.Instant;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.jooq.DSLContext;
import org.jooq.SelectConditionStep;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class DefaultDocumentRepository implements DocumentRepository {

    private final DSLContext dsl;

    @Override
    public Optional<DocumentIndexState> findIndex(int userSeq, long resourceSeq) {
        return index(userSeq, resourceSeq).fetchOptional(DefaultDocumentRepository::toState);
    }

    @Override
    public Optional<DocumentIndexState> lockIndex(int userSeq, long resourceSeq) {
        return index(userSeq, resourceSeq).forUpdate().fetchOptional(DefaultDocumentRepository::toState);
    }

    private SelectConditionStep<TbDocumentIndexRecord> index(int userSeq, long resourceSeq) {
        var i = TB_DOCUMENT_INDEX;
        return dsl.selectFrom(i).where(i.USER_SEQ.eq(userSeq).and(i.RESOURCE_SEQ.eq(resourceSeq)));
    }

    private static DocumentIndexState toState(TbDocumentIndexRecord r) {
        return new DocumentIndexState(
                r.getUserSeq(),
                r.getResourceSeq(),
                r.getVersionNumber(),
                r.getContentKey(),
                r.getStatus(),
                r.getTextLength(),
                r.getChunkCount(),
                r.getTruncated(),
                r.getEmbeddingModel(),
                r.getFailReason(),
                r.getAttempt(),
                r.getTextFormat(),
                r.getOcrPages() == null ? List.of() : List.of(r.getOcrPages()));
    }

    @Override
    public void saveExtracted(DocumentSource source, List<DocumentChunk> chunks, ExtractedText text, int attempt) {
        replaceChunks(source, chunks);
        upsertIndex(
                source,
                DocumentIndexStatus.EXTRACTED,
                text.text().length(),
                chunks.size(),
                text.truncated(),
                null,
                attempt,
                DocumentIndexState.TEXT_FORMAT,
                List.of());
    }

    @Override
    public void savePartial(DocumentSource source, List<DocumentChunk> chunks, ExtractedText text) {
        replaceChunks(source, chunks);
        deleteSummary(source);
        upsertIndex(
                source,
                text.unreadable() ? DocumentIndexStatus.PENDING : DocumentIndexStatus.EXTRACTED,
                text.text().length(),
                chunks.size(),
                true,
                null,
                0,
                DocumentIndexState.TEXT_FORMAT - 1,
                text.unreadablePages());
    }

    @Override
    public void settlePartial(int userSeq, long resourceSeq, boolean truncated) {
        var i = TB_DOCUMENT_INDEX;
        dsl.update(i)
                .set( // 기다리는 동안 색인된 본문은 그대로 둔다
                        i.STATUS,
                        DSL.when(
                                        i.STATUS.eq(DocumentIndexStatus.PENDING),
                                        DSL.val(DocumentIndexStatus.EXTRACTED, i.STATUS))
                                .otherwise(i.STATUS))
                .set(i.TRUNCATED, truncated)
                .setNull(i.OCR_PAGES)
                .set(i.TEXT_FORMAT, DocumentIndexState.TEXT_FORMAT)
                .setNull(i.CLAIMED_UNTIL)
                .set(i.UPDATE_DATE, Instant.now())
                .where(i.USER_SEQ.eq(userSeq).and(i.RESOURCE_SEQ.eq(resourceSeq)))
                .execute();
    }

    private void replaceChunks(DocumentSource source, List<DocumentChunk> chunks) {
        deleteChunks(source.userSeq(), List.of(source.resourceSeq()));
        JooqBatches.insert(dsl, chunks, c -> {
            var record = dsl.newRecord(TB_DOCUMENT_CHUNK);
            record.setUserSeq(source.userSeq());
            record.setResourceSeq(source.resourceSeq());
            record.setVersionNumber(source.versionNumber());
            record.setChunkNo(c.chunkNo());
            record.setContent(c.content());
            record.setCharStart(c.charStart());
            record.setCharEnd(c.charEnd());
            record.setPageNo(c.pageNo());
            record.setTokenCount(c.tokenCount());
            return record;
        });
    }

    @Override
    public void discardDerived(DocumentSource source) {
        deleteSummary(source);
        var i = TB_DOCUMENT_INDEX;
        dsl.update(i)
                .setNull(i.LABEL_CONTENT_KEY)
                .where(i.USER_SEQ.eq(source.userSeq()).and(i.RESOURCE_SEQ.eq(source.resourceSeq())))
                .execute();
    }

    @Override
    public void requestOcr(DocumentSource source, List<Integer> pages) {
        deleteChunks(source.userSeq(), List.of(source.resourceSeq()));
        upsertIndex(source, DocumentIndexStatus.PENDING, 0, 0, false, null, 0, DocumentIndexState.TEXT_FORMAT, pages);
    }

    private void deleteSummary(DocumentSource source) {
        var s = TB_DOCUMENT_SUMMARY;
        dsl.deleteFrom(s)
                .where(s.USER_SEQ
                        .eq(source.userSeq())
                        .and(s.RESOURCE_SEQ.eq(source.resourceSeq()))
                        .and(s.VERSION_NUMBER.eq(source.versionNumber())))
                .execute();
    }

    @Override
    public void keepText(int userSeq, long resourceSeq) {
        var i = TB_DOCUMENT_INDEX;
        dsl.update(i)
                .set(i.TEXT_FORMAT, DocumentIndexState.TEXT_FORMAT)
                .where(i.USER_SEQ.eq(userSeq).and(i.RESOURCE_SEQ.eq(resourceSeq)))
                .execute();
    }

    @Override
    public void saveUnavailable(DocumentSource source, DocumentIndexStatus status, String failReason, int attempt) {
        deleteChunks(source.userSeq(), List.of(source.resourceSeq()));
        upsertIndex(source, status, 0, 0, false, failReason, attempt, DocumentIndexState.TEXT_FORMAT, List.of());
    }

    private void upsertIndex(
            DocumentSource source,
            DocumentIndexStatus status,
            int textLength,
            int chunkCount,
            boolean truncated,
            String failReason,
            int attempt,
            int textFormat,
            List<Integer> ocrPages) {
        var i = TB_DOCUMENT_INDEX;
        Instant now = Instant.now();
        Integer[] pages = ocrPages.isEmpty() ? null : ocrPages.toArray(Integer[]::new);
        dsl.insertInto(i)
                .set(i.USER_SEQ, source.userSeq())
                .set(i.RESOURCE_SEQ, source.resourceSeq())
                .set(i.VERSION_NUMBER, source.versionNumber())
                .set(i.CONTENT_KEY, source.storageKey())
                .set(i.STATUS, status)
                .set(i.TEXT_LENGTH, textLength)
                .set(i.TEXT_FORMAT, textFormat)
                .set(i.CHUNK_COUNT, chunkCount)
                .set(i.OCR_PAGES, pages)
                .set(i.TRUNCATED, truncated)
                .setNull(i.EMBEDDING_MODEL)
                .set(i.FAIL_REASON, failReason)
                .set(i.ATTEMPT, attempt)
                .setNull(i.CLAIMED_UNTIL)
                .set(i.UPDATE_DATE, now)
                .onConflict(i.USER_SEQ, i.RESOURCE_SEQ)
                .doUpdate()
                .set(i.VERSION_NUMBER, source.versionNumber())
                .set(i.CONTENT_KEY, source.storageKey())
                .set(i.STATUS, status)
                .set(i.TEXT_LENGTH, textLength)
                .set(i.TEXT_FORMAT, textFormat)
                .set(i.CHUNK_COUNT, chunkCount)
                .set(i.OCR_PAGES, pages)
                .set(i.TRUNCATED, truncated)
                .setNull(i.EMBEDDING_MODEL)
                .set(i.FAIL_REASON, failReason)
                .set(i.ATTEMPT, attempt)
                .setNull(i.CLAIMED_UNTIL)
                .set(i.UPDATE_DATE, now)
                .execute();
    }

    @Override
    public List<DocumentChunk> findRawChunks(int userSeq, long resourceSeq, int versionNumber) {
        var c = TB_DOCUMENT_CHUNK;
        return dsl.selectFrom(c)
                .where(c.USER_SEQ
                        .eq(userSeq)
                        .and(c.RESOURCE_SEQ.eq(resourceSeq))
                        .and(c.VERSION_NUMBER.eq(versionNumber)))
                .orderBy(c.CHUNK_NO)
                .fetch(r -> new DocumentChunk(
                        r.getChunkNo(),
                        r.getContent(),
                        r.getCharStart(),
                        r.getCharEnd(),
                        r.getPageNo(),
                        r.getTokenCount()));
    }

    @Override
    public int markIndexed(int userSeq, long resourceSeq, String contentKey, String embeddingModel) {
        var i = TB_DOCUMENT_INDEX;
        return dsl.update(i)
                .set(i.STATUS, DocumentIndexStatus.INDEXED)
                .set(i.EMBEDDING_MODEL, embeddingModel)
                .set(i.UPDATE_DATE, Instant.now())
                .where(i.USER_SEQ.eq(userSeq).and(i.RESOURCE_SEQ.eq(resourceSeq)))
                .and(i.CONTENT_KEY.eq(contentKey))
                .and(i.STATUS.in(DocumentIndexStatus.HAS_CHUNKS))
                .execute();
    }

    @Override
    public Optional<DocumentSummary> findSummary(int userSeq, long resourceSeq, int versionNumber) {
        var s = TB_DOCUMENT_SUMMARY;
        return dsl.selectFrom(s)
                .where(s.USER_SEQ
                        .eq(userSeq)
                        .and(s.RESOURCE_SEQ.eq(resourceSeq))
                        .and(s.VERSION_NUMBER.eq(versionNumber)))
                .fetchOptional(r -> new DocumentSummary(
                        r.getUserSeq(),
                        r.getResourceSeq(),
                        r.getVersionNumber(),
                        r.getContentKey(),
                        r.getSummary(),
                        r.getModel(),
                        r.getPromptVersion(),
                        r.getInputTokens(),
                        r.getOutputTokens(),
                        r.getRegisterUserSeq(),
                        r.getRegisterDate()));
    }

    @Override
    public void saveSummary(DocumentSummary summary) {
        var s = TB_DOCUMENT_SUMMARY;
        dsl.insertInto(s)
                .set(s.USER_SEQ, summary.userSeq())
                .set(s.RESOURCE_SEQ, summary.resourceSeq())
                .set(s.VERSION_NUMBER, summary.versionNumber())
                .set(s.CONTENT_KEY, summary.contentKey())
                .set(s.SUMMARY, summary.summary())
                .set(s.MODEL, summary.model())
                .set(s.PROMPT_VERSION, summary.promptVersion())
                .set(s.INPUT_TOKENS, summary.inputTokens())
                .set(s.OUTPUT_TOKENS, summary.outputTokens())
                .set(s.REGISTER_USER_SEQ, summary.registerUserSeq())
                .set(s.REGISTER_DATE, summary.registerDate())
                .onConflict(s.USER_SEQ, s.RESOURCE_SEQ, s.VERSION_NUMBER)
                .doUpdate()
                .set(s.CONTENT_KEY, DSL.excluded(s.CONTENT_KEY))
                .set(s.SUMMARY, DSL.excluded(s.SUMMARY))
                .set(s.MODEL, DSL.excluded(s.MODEL))
                .set(s.PROMPT_VERSION, DSL.excluded(s.PROMPT_VERSION))
                .set(s.INPUT_TOKENS, DSL.excluded(s.INPUT_TOKENS))
                .set(s.OUTPUT_TOKENS, DSL.excluded(s.OUTPUT_TOKENS))
                .set(s.REGISTER_USER_SEQ, DSL.excluded(s.REGISTER_USER_SEQ))
                .set(s.REGISTER_DATE, DSL.excluded(s.REGISTER_DATE))
                .execute();
    }

    @Override
    public Integer findTenantSeq(int userSeq) {
        return dsl.select(TB_USER.TENANT_SEQ)
                .from(TB_USER)
                .where(TB_USER.USER_SEQ.eq(userSeq))
                .fetchOne(TB_USER.TENANT_SEQ);
    }

    @Override
    public Set<Long> findSharedRoots(int requestUserSeq) {
        var t = TB_SHARE_TARGET;
        var s = TB_SHARE;
        return Set.copyOf(dsl.selectDistinct(t.RESOURCE_SEQ)
                .from(t)
                .join(s)
                .on(s.USER_SEQ.eq(t.SHARED_BY_USER_SEQ).and(s.SHARE_SEQ.eq(t.SHARE_SEQ)))
                .where(t.USER_SEQ
                        .eq(requestUserSeq)
                        .and(t.CAN_VIEW.eq(true))
                        .and(s.EXPIRE_DATE.isNull().or(s.EXPIRE_DATE.gt(DSL.currentInstant()))))
                .fetch(t.RESOURCE_SEQ));
    }

    @Override
    public void deleteAll(int userSeq, Collection<Long> resourceSeqs) {
        if (resourceSeqs.isEmpty()) {
            return;
        }
        deleteChunks(userSeq, resourceSeqs);
        dsl.deleteFrom(TB_DOCUMENT_SUMMARY)
                .where(TB_DOCUMENT_SUMMARY.USER_SEQ.eq(userSeq).and(TB_DOCUMENT_SUMMARY.RESOURCE_SEQ.in(resourceSeqs)))
                .execute();
        dsl.deleteFrom(TB_DOCUMENT_INDEX)
                .where(TB_DOCUMENT_INDEX.USER_SEQ.eq(userSeq).and(TB_DOCUMENT_INDEX.RESOURCE_SEQ.in(resourceSeqs)))
                .execute();
    }

    @Override
    public void deleteAllOfUser(int userSeq) {
        dsl.deleteFrom(TB_DOCUMENT_CHUNK)
                .where(TB_DOCUMENT_CHUNK.USER_SEQ.eq(userSeq))
                .execute();
        dsl.deleteFrom(TB_DOCUMENT_SUMMARY)
                .where(TB_DOCUMENT_SUMMARY.USER_SEQ.eq(userSeq))
                .execute();
        dsl.deleteFrom(TB_DOCUMENT_INDEX)
                .where(TB_DOCUMENT_INDEX.USER_SEQ.eq(userSeq))
                .execute();
        dsl.deleteFrom(TB_OCR_TURN).where(TB_OCR_TURN.USER_SEQ.eq(userSeq)).execute();
    }

    @Override
    public void changeOwner(int fromUserSeq, int toUserSeq, Collection<Long> resourceSeqs) {
        if (resourceSeqs.isEmpty() || fromUserSeq == toUserSeq) {
            return;
        }
        // 파티션 키 변경 — PG 가 행을 새 파티션으로 옮긴다
        dsl.update(TB_DOCUMENT_CHUNK)
                .set(TB_DOCUMENT_CHUNK.USER_SEQ, toUserSeq)
                .where(TB_DOCUMENT_CHUNK.USER_SEQ.eq(fromUserSeq).and(TB_DOCUMENT_CHUNK.RESOURCE_SEQ.in(resourceSeqs)))
                .execute();
        dsl.update(TB_DOCUMENT_SUMMARY)
                .set(TB_DOCUMENT_SUMMARY.USER_SEQ, toUserSeq)
                .where(TB_DOCUMENT_SUMMARY
                        .USER_SEQ
                        .eq(fromUserSeq)
                        .and(TB_DOCUMENT_SUMMARY.RESOURCE_SEQ.in(resourceSeqs)))
                .execute();
        dsl.update(TB_DOCUMENT_INDEX)
                .set(TB_DOCUMENT_INDEX.USER_SEQ, toUserSeq)
                .where(TB_DOCUMENT_INDEX.USER_SEQ.eq(fromUserSeq).and(TB_DOCUMENT_INDEX.RESOURCE_SEQ.in(resourceSeqs)))
                .execute();
    }

    @Override
    public Map<DocumentIndexStatus, Long> countByStatus() {
        return toStatusMap(dsl.select(TB_DOCUMENT_INDEX.STATUS, DSL.count())
                .from(TB_DOCUMENT_INDEX)
                .groupBy(TB_DOCUMENT_INDEX.STATUS)
                .fetchMap(TB_DOCUMENT_INDEX.STATUS, DSL.count()));
    }

    @Override
    public Map<DocumentIndexStatus, Long> countByStatusOfTenant(Integer tenantSeq) {
        var tenantCondition = tenantSeq == null ? TB_USER.TENANT_SEQ.isNull() : TB_USER.TENANT_SEQ.eq(tenantSeq);
        return toStatusMap(dsl.select(TB_DOCUMENT_INDEX.STATUS, DSL.count())
                .from(TB_DOCUMENT_INDEX)
                .join(TB_USER)
                .on(TB_USER.USER_SEQ.eq(TB_DOCUMENT_INDEX.USER_SEQ))
                .where(tenantCondition)
                .groupBy(TB_DOCUMENT_INDEX.STATUS)
                .fetchMap(TB_DOCUMENT_INDEX.STATUS, DSL.count()));
    }

    private void deleteChunks(int userSeq, Collection<Long> resourceSeqs) {
        dsl.deleteFrom(TB_DOCUMENT_CHUNK)
                .where(TB_DOCUMENT_CHUNK.USER_SEQ.eq(userSeq).and(TB_DOCUMENT_CHUNK.RESOURCE_SEQ.in(resourceSeqs)))
                .execute();
    }

    private static Map<DocumentIndexStatus, Long> toStatusMap(Map<DocumentIndexStatus, Integer> counts) {
        var result = new EnumMap<DocumentIndexStatus, Long>(DocumentIndexStatus.class);
        for (var status : DocumentIndexStatus.values()) {
            result.put(status, counts.getOrDefault(status, 0).longValue());
        }
        return result;
    }
}
