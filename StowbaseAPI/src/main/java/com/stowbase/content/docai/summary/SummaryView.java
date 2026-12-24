package com.stowbase.content.docai.summary;

import java.time.Instant;

/**
 * 요약 조회 결과.
 *
 * @param summary   READY 일 때만 값
 * @param truncated 본문이 글자 수 상한에서 잘려 앞부분만 요약했는지
 */
public record SummaryView(
        SummaryStatus status,
        String summary,
        String model,
        Instant generatedAt,
        Integer versionNumber,
        boolean truncated) {

    static SummaryView of(SummaryStatus status) {
        return new SummaryView(status, null, null, null, null, false);
    }

    static SummaryView ready(DocumentSummary summary, boolean truncated) {
        return new SummaryView(
                SummaryStatus.READY,
                summary.summary(),
                summary.model(),
                summary.registerDate(),
                summary.versionNumber(),
                truncated);
    }
}
