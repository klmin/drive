package com.stowbase.content.docai.compare;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.content.docai.exception.DocumentAiErrorCode;
import com.stowbase.content.docai.source.DocumentSource;
import com.stowbase.content.docai.source.LiveFileFinder;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class VersionSummaryServiceTest {

    private static final int OWNER = 3;
    private static final int VIEWER = 4;
    private static final long FILE = 10;
    private static final long OLD = 100;
    private static final List<TextChange> CHANGES =
            List.of(new TextChange(List.of(new TextChange.Segment(TextChange.Type.INSERTED, "새 글"))));

    private final LiveFileFinder files = mock(LiveFileFinder.class);
    private final VersionCompareService compare = mock(VersionCompareService.class);
    private final ChangeSummarizer summarizer = mock(ChangeSummarizer.class);
    private final VersionSummaryService service = new VersionSummaryService(files, compare, summarizer);

    @BeforeEach
    void file() {
        var file = mock(DocumentSource.class);
        given(file.name()).willReturn("a.txt");
        given(files.require(OWNER, FILE)).willReturn(file);
    }

    @Test
    void 바뀐_곳을_요약한다() {
        compared(CompareStatus.COMPARED, CHANGES, false);
        given(summarizer.summarize("a.txt", CHANGES)).willReturn(new ChangeSummarizer.Result("요약", false));

        assertThat(summarize()).isEqualTo(new VersionSummary(CompareStatus.COMPARED, 1, 2, "요약", false));
    }

    @Test
    void 비교가_뒤쪽을_뺐으면_일부만_요약한_것이다() {
        compared(CompareStatus.COMPARED, CHANGES, true);
        given(summarizer.summarize("a.txt", CHANGES)).willReturn(new ChangeSummarizer.Result("요약", false));

        assertThat(summarize().partial()).isTrue();
    }

    @Test
    void 바뀐_글이_없거나_비교하지_못하면_AI_를_부르지_않는다() {
        compared(CompareStatus.COMPARED, List.of(), false);
        assertThat(summarize().summary()).isNull();

        compared(CompareStatus.TOO_LARGE, List.of(), false);
        assertThat(summarize().status()).isEqualTo(CompareStatus.TOO_LARGE);

        verifyNoInteractions(summarizer);
    }

    @Test
    void 테넌트가_문서_AI_를_껐으면_비교도_하지_않는다() {
        given(files.require(OWNER, FILE)).willThrow(ApiRuntimeException.type(DocumentAiErrorCode.TENANT_DISABLED));

        assertThatThrownBy(this::summarize).isInstanceOf(ApiRuntimeException.class);
        verifyNoInteractions(compare, summarizer);
    }

    @Test
    void AI_가_실패하면_요약_실패로_알린다() {
        compared(CompareStatus.COMPARED, CHANGES, false);
        given(summarizer.summarize(any(), any())).willThrow(new IllegalStateException("timeout"));

        assertThatThrownBy(this::summarize)
                .isInstanceOfSatisfying(
                        ApiRuntimeException.class,
                        e -> assertThat(e.getCode()).isEqualTo(DocumentAiErrorCode.SUMMARY_FAILED));
    }

    private void compared(CompareStatus status, List<TextChange> changes, boolean more) {
        given(compare.compare(OWNER, FILE, OLD, null, VIEWER))
                .willReturn(new VersionComparison(status, 1, 2, changes, List.of(), more));
    }

    private VersionSummary summarize() {
        return service.summarize(OWNER, FILE, OLD, null, VIEWER);
    }
}
