package com.stowbase.content.adapter.in.web.compare;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.stowbase.audit.enums.EventName;
import com.stowbase.common.ratelimit.HeavyApiRateLimitGuard;
import com.stowbase.content.adapter.in.web.compare.usecase.VersionCompareUseCase;
import com.stowbase.content.docai.compare.CompareStatus;
import com.stowbase.content.docai.compare.TextChange;
import com.stowbase.content.docai.compare.VersionCompareService;
import com.stowbase.content.docai.compare.VersionComparison;
import com.stowbase.drive.resource.audit.ResourceAuditService;
import java.util.List;
import org.junit.jupiter.api.Test;

/** 감사 로그 — 본문이 드러난 비교만 미리보기로 남긴다 */
class VersionCompareUseCaseTest {

    private static final int OWNER = 3;
    private static final int VIEWER = 4;

    private final VersionCompareService service = mock(VersionCompareService.class);
    private final ResourceAuditService audit = mock(ResourceAuditService.class);
    private final HeavyApiRateLimitGuard rateLimit = mock(HeavyApiRateLimitGuard.class);
    private final VersionCompareUseCase useCase = new VersionCompareUseCase(service, rateLimit, audit);

    @Test
    void 바뀐_글을_보여_주면_남긴다() {
        given(service.compare(OWNER, 10, 100, null, VIEWER))
                .willReturn(new VersionComparison(
                        CompareStatus.COMPARED,
                        1,
                        2,
                        List.of(new TextChange(List.of(new TextChange.Segment(TextChange.Type.INSERTED, "새 글")))),
                        false));

        useCase.compare(10, OWNER, 100, null, VIEWER);

        verify(rateLimit).checkVersionCompare(VIEWER);
        verify(audit).record(EventName.FILE_PREVIEW, 10L, OWNER);
    }

    @Test
    void 보여_준_글이_없으면_남기지_않는다() {
        given(service.compare(OWNER, 10, 100, null, VIEWER))
                .willReturn(new VersionComparison(CompareStatus.TOO_LARGE, 1, 2, List.of(), false));

        useCase.compare(10, OWNER, 100, null, VIEWER);

        verify(audit, never()).record(any(), any(Long.class), any());
    }
}
