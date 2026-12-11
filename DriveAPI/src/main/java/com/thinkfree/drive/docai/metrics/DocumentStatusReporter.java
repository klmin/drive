package com.thinkfree.drive.docai.metrics;

import com.thinkfree.drive.docai.repository.DocumentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 상태별 건수 지표(drive.docai.documents{status}) 주기 갱신 — 집계 한 번(status 인덱스)이라 가볍다 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "drive.document.enabled", havingValue = "true")
public class DocumentStatusReporter {

    private final DocumentRepository documentRepository;
    private final DocumentAiMetrics metrics;

    @Scheduled(fixedDelayString = "${drive.document.status-report-interval:30s}", initialDelayString = "10s")
    public void report() {
        try {
            metrics.documentCounts(documentRepository.countByStatus());
        } catch (RuntimeException e) {
            log.warn("[DocumentStatusReporter] count failed", e);
        }
    }
}
