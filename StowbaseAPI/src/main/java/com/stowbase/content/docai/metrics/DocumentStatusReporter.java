package com.stowbase.content.docai.metrics;

import com.stowbase.content.docai.repository.DocumentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 상태별 건수 지표(stowbase.docai.documents{status}) 주기 갱신 — 집계 한 번(status 인덱스)이라 가볍다 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DocumentStatusReporter {

    private final DocumentRepository documentRepository;
    private final DocumentAiMetrics metrics;

    @Scheduled(fixedDelayString = "${stowbase.document.status-report-interval:30s}", initialDelayString = "10s")
    public void report() {
        try {
            metrics.documentCounts(documentRepository.countByStatus());
        } catch (RuntimeException e) {
            log.warn("[DocumentStatusReporter] count failed", e);
        }
    }
}
