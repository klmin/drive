package com.stowbase.content.adapter.in.web.compare;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.stowbase.audit.enums.EventName;
import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.common.ratelimit.HeavyApiRateLimitGuard;
import com.stowbase.content.adapter.in.web.compare.usecase.VersionCompareUseCase;
import com.stowbase.content.docai.compare.CompareStatus;
import com.stowbase.content.docai.compare.TextChange;
import com.stowbase.content.docai.compare.VersionCompareService;
import com.stowbase.content.docai.compare.VersionComparison;
import com.stowbase.content.docai.compare.VersionSummary;
import com.stowbase.content.docai.compare.VersionSummaryService;
import com.stowbase.content.docai.exception.DocumentAiErrorCode;
import com.stowbase.drive.resource.audit.ResourceAuditService;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

/** 감사 로그 — 본문이 드러난 비교만 미리보기로 남긴다 */
class VersionCompareUseCaseTest {

    private static final int OWNER = 3;
    private static final int VIEWER = 4;

    private final VersionCompareService service = mock(VersionCompareService.class);
    private final ResourceAuditService audit = mock(ResourceAuditService.class);
    private final HeavyApiRateLimitGuard rateLimit = mock(HeavyApiRateLimitGuard.class);
    private final VersionSummaryService summaryService = mock(VersionSummaryService.class);

    @SuppressWarnings("unchecked")
    private final ObjectProvider<VersionSummaryService> summaryProvider = mock(ObjectProvider.class);

    private final VersionCompareUseCase useCase = new VersionCompareUseCase(service, summaryProvider, rateLimit, audit);

    @Test
    void 바뀐_글을_보여_주면_남긴다() {
        given(service.compare(OWNER, 10, 100, null, VIEWER))
                .willReturn(new VersionComparison(
                        CompareStatus.COMPARED,
                        1,
                        2,
                        List.of(new TextChange(List.of(new TextChange.Segment(TextChange.Type.INSERTED, "새 글")))),
                        List.of(),
                        false));

        useCase.compare(10, OWNER, 100, null, VIEWER);

        verify(rateLimit).checkVersionCompare(VIEWER);
        verify(audit).record(EventName.FILE_PREVIEW, 10L, OWNER);
    }

    @Test
    void 보여_준_글이_없으면_남기지_않는다() {
        given(service.compare(OWNER, 10, 100, null, VIEWER))
                .willReturn(new VersionComparison(CompareStatus.TOO_LARGE, 1, 2, List.of(), List.of(), false));

        useCase.compare(10, OWNER, 100, null, VIEWER);

        verify(audit, never()).record(any(), any(Long.class), any());
    }

    @Test
    void 요약도_횟수를_세고_내용이_드러났으면_남긴다() {
        given(summaryProvider.getIfAvailable()).willReturn(summaryService);
        given(summaryService.summarize(OWNER, 10, 100, null, VIEWER))
                .willReturn(new VersionSummary(CompareStatus.COMPARED, 1, 2, "요약", false))
                .willReturn(new VersionSummary(CompareStatus.COMPARED, 1, 2, null, false));

        useCase.summarize(10, OWNER, 100, null, VIEWER);
        useCase.summarize(10, OWNER, 100, null, VIEWER);

        verify(rateLimit, times(2)).checkVersionCompare(VIEWER);
        verify(audit, times(1)).record(EventName.FILE_PREVIEW, 10L, OWNER);
    }

    @Test
    void AI_가_없는_서버면_요약하지_않는다() {
        assertThatThrownBy(() -> useCase.summarize(10, OWNER, 100, null, VIEWER))
                .isInstanceOfSatisfying(
                        ApiRuntimeException.class,
                        e -> assertThat(e.getCode()).isEqualTo(DocumentAiErrorCode.DISABLED));
        verify(rateLimit, never()).checkVersionCompare(VIEWER);
    }
}
