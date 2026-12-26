package com.stowbase.content.docai.metadata;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.stowbase.common.outbox.model.OutboxEvent;
import com.stowbase.common.outbox.model.OutboxEventType;
import com.stowbase.common.outbox.model.OutboxMessage;
import com.stowbase.common.outbox.service.OutboxAppender;
import com.stowbase.content.docai.index.SearchIndex;
import com.stowbase.content.docai.label.DocumentLabelLookup;
import com.stowbase.content.docai.metrics.DocumentAiMetrics;
import com.stowbase.content.docai.model.DocumentIndexState;
import com.stowbase.content.docai.model.DocumentIndexStatus;
import com.stowbase.content.docai.repository.DocumentRepository;
import com.stowbase.content.docai.source.DocumentSource;
import com.stowbase.content.docai.source.DocumentSourceReader;
import com.stowbase.drive.resource.enums.ResourceType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.ResourceAccessException;

class DocumentMetadataServiceTest {

    private static final int USER = 10;

    private final DocumentSourceReader sourceReader = mock(DocumentSourceReader.class);
    private final DocumentRepository repository = mock(DocumentRepository.class);
    private final SearchIndex index = mock(SearchIndex.class);
    private final OutboxAppender outbox = mock(OutboxAppender.class);
    private final TransactionTemplate tx = mock(TransactionTemplate.class);
    private final DocumentLabelLookup labelLookup = mock(DocumentLabelLookup.class);
    private final DocumentMetadataService service = new DocumentMetadataService(
            sourceReader, repository, index, outbox, tx, mock(DocumentAiMetrics.class), labelLookup);

    @BeforeEach
    void setUp() {
        doAnswer(i -> {
                    i.<Consumer<TransactionStatus>>getArgument(0).accept(null);
                    return null;
                })
                .when(tx)
                .executeWithoutResult(any());
    }

    @Test
    void 색인이_죽어도_영구_삭제한_파일의_본문은_DB_에서_지우고_다시_시도하게_한다() {
        doThrow(new ResourceAccessException("down")).when(index).deleteResources(any());

        assertThatThrownBy(() -> service.apply(message(OutboxEvent.purged(USER, 1, List.of(1L, 2L)))))
                .isInstanceOf(ResourceAccessException.class);

        verify(repository).deleteAll(USER, List.of(1L, 2L));
    }

    @Test
    void 색인이_죽어도_삭제한_계정의_본문은_DB_에서_지우고_다시_시도하게_한다() {
        doThrow(new ResourceAccessException("down")).when(index).deleteByOwner(USER);

        assertThatThrownBy(() -> service.apply(message(OutboxEvent.userPurged(USER))))
                .isInstanceOf(ResourceAccessException.class);

        verify(repository).deleteAllOfUser(USER);
    }

    @Test
    void 늦게_온_휴지통_이벤트는_이미_복원된_파일을_색인에서_지우지_않는다() {
        when(sourceReader.find(anyInt(), anyLong())).thenReturn(Optional.of(file(false)));

        service.apply(message(OutboxEvent.trashed(USER, 1)));

        verifyNoInteractions(index);
    }

    @Test
    void 휴지통에_있는_파일은_색인에서_지운다() {
        when(sourceReader.find(anyInt(), anyLong())).thenReturn(Optional.of(file(true)));

        service.apply(message(OutboxEvent.trashed(USER, 1)));

        verify(index).deleteResources(List.of(1L));
    }

    @Test
    void OCR_을_기다리던_파일은_복원해도_대기열에_그대로_있다() {
        when(sourceReader.find(anyInt(), anyLong())).thenReturn(Optional.of(file(false)));
        when(repository.lockIndex(USER, 1))
                .thenReturn(Optional.of(new DocumentIndexState(
                        USER,
                        1,
                        1,
                        "key",
                        DocumentIndexStatus.PENDING,
                        0,
                        0,
                        false,
                        null,
                        null,
                        1,
                        DocumentIndexState.TEXT_FORMAT,
                        List.of())));

        service.apply(message(OutboxEvent.restored(USER, 1)));

        verify(outbox).appendAll(List.of());
    }

    @Test
    void 소유자가_바뀌면_색인은_끝났어도_분류가_없는_파일만_다시_요청한다() {
        int from = 9;
        when(sourceReader.find(USER, 1)).thenReturn(Optional.of(file(false)));
        when(repository.lockIndex(USER, 1))
                .thenReturn(Optional.of(new DocumentIndexState(
                        USER,
                        1,
                        1,
                        "key",
                        DocumentIndexStatus.INDEXED,
                        1,
                        1,
                        false,
                        "model#2",
                        null,
                        1,
                        DocumentIndexState.TEXT_FORMAT,
                        List.of())));

        when(labelLookup.unlabelled(USER, List.of(1L))).thenReturn(Set.of());
        service.apply(message(OutboxEvent.moved(USER, 1, from)));
        verify(outbox).appendAll(List.of());

        when(labelLookup.unlabelled(USER, List.of(1L))).thenReturn(Set.of(1L));
        service.apply(message(OutboxEvent.moved(USER, 1, from)));
        verify(outbox)
                .appendAll(argThat(events ->
                        events.size() == 1 && events.iterator().next().eventType() == OutboxEventType.EXTRACTED));
    }

    private static DocumentSource file(boolean deleted) {
        return new DocumentSource(
                USER,
                1,
                1,
                ResourceType.FILE,
                "a.txt",
                "txt",
                "text/plain",
                1,
                "key",
                1,
                deleted,
                List.of(),
                Instant.now());
    }

    private static OutboxMessage message(OutboxEvent e) {
        return new OutboxMessage(
                1, e.aggregateType(), e.aggregateSeq(), e.userSeq(), e.eventType(), e.payload(), Instant.now());
    }
}
