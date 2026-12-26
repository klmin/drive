package com.stowbase.content.docai.compare;

import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.content.docai.exception.DocumentAiErrorCode;
import com.stowbase.content.docai.source.DocumentSource;
import com.stowbase.content.docai.source.LiveFileFinder;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 버전 비교 결과를 AI 로 요약한다. 바뀐 글이 외부 AI 로 나가므로 비교와 달리 테넌트가 문서 AI 를 켰어야 한다.
 * 저장하지 않는다 — 누를 때마다 다시 비교하고 요약한다. 권한은 컨트롤러가 이미 확인했다.
 */
@Slf4j
@RequiredArgsConstructor
public class VersionSummaryService {

    private final LiveFileFinder liveFileFinder;
    private final VersionCompareService compareService;
    private final ChangeSummarizer summarizer;

    public VersionSummary summarize(int userSeq, long resourceSeq, long fromSeq, Long toSeq, int requestUserSeq) {
        DocumentSource file = liveFileFinder.require(userSeq, resourceSeq);
        var comparison = compareService.compare(userSeq, resourceSeq, fromSeq, toSeq, requestUserSeq);
        if (comparison.changes().isEmpty()) {
            return summary(comparison, null, false);
        }
        try {
            var result = summarizer.summarize(file.name(), comparison.changes());
            return summary(comparison, result.summary(), comparison.more() || result.partial());
        } catch (RuntimeException e) {
            log.warn("[VersionSummary] summarize failed userSeq={} resourceSeq={}", userSeq, resourceSeq, e);
            throw ApiRuntimeException.type(DocumentAiErrorCode.SUMMARY_FAILED);
        }
    }

    private static VersionSummary summary(VersionComparison comparison, String text, boolean partial) {
        return new VersionSummary(comparison.status(), comparison.fromVersion(), comparison.toVersion(), text, partial);
    }
}
