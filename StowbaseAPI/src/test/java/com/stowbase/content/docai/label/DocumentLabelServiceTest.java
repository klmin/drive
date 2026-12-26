package com.stowbase.content.docai.label;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.stowbase.content.docai.extract.DocumentChunk;
import com.stowbase.content.docai.model.DocumentIndexState;
import com.stowbase.content.docai.model.DocumentIndexStatus;
import com.stowbase.content.docai.repository.DocumentRepository;
import com.stowbase.content.docai.source.DocumentSource;
import com.stowbase.content.docai.source.DocumentSourceReader;
import com.stowbase.content.docai.tenant.DocumentAiTenantPolicy;
import com.stowbase.content.malware.guard.MalwareGuard;
import com.stowbase.drive.resource.enums.ResourceType;
import com.stowbase.drive.resource.insight.DocumentLabels;
import com.stowbase.drive.resource.insight.DocumentTag;
import com.stowbase.drive.resource.insight.DocumentType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DocumentLabelServiceTest {

    private static final int USER = 7;
    private static final long FILE = 11;
    private static final String KEY = "key-1";
    private static final String VERSION = "v9";
    private static final DocumentLabels LABELS = new DocumentLabels(DocumentType.REPORT, List.of(DocumentTag.FINANCE));

    /** OCR 을 기다리는 동안의 판 — 지금 판을 넘기면 저장되지 않는다 */
    private static final int TEXT_FORMAT = DocumentIndexState.TEXT_FORMAT - 1;

    @Mock
    DocumentSourceReader sourceReader;

    @Mock
    DocumentAiTenantPolicy tenantPolicy;

    @Mock
    DocumentRepository documentRepository;

    @Mock
    DocumentLabelRepository labelRepository;

    @Mock
    MalwareGuard malwareGuard;

    @Mock
    DocumentClassifier classifier;

    @InjectMocks
    DocumentLabelService service;

    @BeforeEach
    void extracted() {
        lenient()
                .when(documentRepository.findIndex(USER, FILE))
                .thenReturn(Optional.of(state(DocumentIndexStatus.EXTRACTED)));
        lenient().when(sourceReader.find(USER, FILE)).thenReturn(Optional.of(source(KEY)));
        lenient().when(tenantPolicy.isEnabled(1)).thenReturn(true);
        lenient().when(documentRepository.findChunks(USER, FILE, 2)).thenReturn(List.of(chunk(0, "본문")));
        lenient().when(classifier.version()).thenReturn(VERSION);
        lenient().when(classifier.classify("a.txt", "본문")).thenReturn(LABELS);
    }

    @Test
    void 추출한_내용의_key_로_저장한다() {
        when(labelRepository.save(USER, FILE, KEY, TEXT_FORMAT, LABELS, VERSION))
                .thenReturn(true);

        assertThat(service.label(USER, FILE)).isTrue();
    }

    @Test
    void 분류하지_않는_제공자의_빈_결과는_다른_판으로_남긴다() {
        new DocumentLabelService(
                        sourceReader,
                        tenantPolicy,
                        documentRepository,
                        labelRepository,
                        malwareGuard,
                        DocumentClassifier.NONE)
                .label(USER, FILE);

        verify(labelRepository).save(USER, FILE, KEY, TEXT_FORMAT, DocumentLabels.EMPTY, "none");
        assertThat(ChatModelClassifier.VERSION).isNotEqualTo("none"); // openai 로 바꾸고 백필하면 다시 분류한다
    }

    @Test
    void 문서_AI_를_끈_테넌트의_본문은_보내지_않는다() {
        when(tenantPolicy.isEnabled(1)).thenReturn(false);

        assertSkipped();
    }

    @Test
    void 이미_분류한_내용은_다시_부르지_않는다() {
        when(labelRepository.isLabelled(USER, FILE, KEY, VERSION)).thenReturn(true);

        assertSkipped();
    }

    @Test
    void 감염된_파일은_분류하지_않는다() {
        when(malwareGuard.isInfected(KEY)).thenReturn(true);

        assertSkipped();
    }

    @Test
    void 본문이_없거나_그_사이_새_내용이_올라왔으면_건너뛴다() {
        when(documentRepository.findIndex(USER, FILE)).thenReturn(Optional.of(state(DocumentIndexStatus.UNSUPPORTED)));
        assertSkipped();

        when(documentRepository.findIndex(USER, FILE)).thenReturn(Optional.of(state(DocumentIndexStatus.INDEXED)));
        when(sourceReader.find(USER, FILE)).thenReturn(Optional.of(source("key-2")));
        assertSkipped();
    }

    @Test
    void 분류가_실패하면_아무것도_남기지_않고_던진다() {
        when(classifier.classify("a.txt", "본문")).thenThrow(new IllegalStateException("429"));

        assertThatThrownBy(() -> service.label(USER, FILE)).hasMessage("429");
        verify(labelRepository, never()).save(anyInt(), anyLong(), any(), anyInt(), any(), any());
    }

    @Test
    void 긴_문서는_앞부분만_보낸다() {
        List<DocumentChunk> chunks = IntStream.range(0, 50)
                .mapToObj(i -> chunk(i, "가나다라".repeat(200)))
                .toList();

        String text = DocumentLabelService.beginning(chunks);

        assertThat(text).isNotEmpty();
        assertThat(text.length())
                .isLessThan(chunks.stream().mapToInt(c -> c.content().length()).sum() / 4);
        assertThat(DocumentLabelService.beginning(List.of(chunk(0, "가".repeat(50_000)))))
                .hasSize(50_000);
    }

    private void assertSkipped() {
        assertThat(service.label(USER, FILE)).isFalse();
        verify(classifier, never()).classify(any(), any());
    }

    private static DocumentChunk chunk(int no, String content) {
        int start = no * content.length();
        return new DocumentChunk(no, content, start, start + content.length(), null, 1);
    }

    private static DocumentIndexState state(DocumentIndexStatus status) {
        return new DocumentIndexState(USER, FILE, 2, KEY, status, 10, 1, false, null, null, 1, TEXT_FORMAT, List.of());
    }

    private static DocumentSource source(String key) {
        return new DocumentSource(
                USER,
                FILE,
                1,
                ResourceType.FILE,
                "a.txt",
                "txt",
                "text/plain",
                1,
                key,
                2,
                false,
                List.of(),
                Instant.now());
    }
}
