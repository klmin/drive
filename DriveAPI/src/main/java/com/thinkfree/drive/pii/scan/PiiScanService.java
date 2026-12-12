package com.thinkfree.drive.pii.scan;

import com.thinkfree.drive.docai.model.DocumentIndexState;
import com.thinkfree.drive.docai.repository.DocumentRepository;
import com.thinkfree.drive.docai.source.DocumentSource;
import com.thinkfree.drive.docai.source.DocumentSourceReader;
import com.thinkfree.drive.pii.detect.PiiDetector;
import com.thinkfree.drive.pii.detect.PiiLevel;
import com.thinkfree.drive.pii.detect.TextSegment;
import com.thinkfree.drive.pii.policy.PiiTenantPolicy;
import lombok.RequiredArgsConstructor;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * 추출 완료(EXTRACTED) 이벤트 → 문서 AI 청크(PG)에서 민감정보를 찾아 내용(key) 단위로 남긴다.
 * <ul>
 *   <li>멱등: 이벤트가 아니라 PG 현재 상태로 판단한다. 지금 내용의 결과가 같은 탐지 판으로 이미 있으면 건너뛴다</li>
 *   <li>원본 파일은 읽지 않는다 — 추출하지 못한 파일(지원하지 않는 형식·스캔본 등)은 결과가 없다(검사 전)</li>
 * </ul>
 */
@RequiredArgsConstructor
public class PiiScanService {

    public enum Outcome { HIGH, LOW, NONE, ALREADY_SCANNED, NOT_EXTRACTED, TENANT_DISABLED }

    private final DocumentSourceReader sourceReader;
    private final DocumentRepository documentRepository;
    private final PiiScanRepository scanRepository;
    private final PiiTenantPolicy tenantPolicy;
    private final PiiDetector detector;
    private final int lowThreshold;
    private final PiiMetrics metrics;

    public Outcome scan(int userSeq, long resourceSeq) {
        DocumentIndexState state = documentRepository.findIndex(userSeq, resourceSeq).orElse(null);
        if (state == null || !state.status().hasChunks()) {
            return Outcome.NOT_EXTRACTED;
        }
        DocumentSource source = sourceReader.find(userSeq, resourceSeq).orElse(null);
        // 휴지통·삭제·새 내용(다음 추출 이벤트가 온다)
        if (source == null || !source.isLiveFile() || !Objects.equals(source.storageKey(), state.contentKey())) {
            return Outcome.NOT_EXTRACTED;
        }
        if (!tenantPolicy.isEnabled(source.tenantSeq())) {
            return Outcome.TENANT_DISABLED;
        }
        boolean current = scanRepository.find(state.contentKey()).map(s -> s.detectorVersion() >= PiiDetector.VERSION).orElse(false);
        if (current) {
            return Outcome.ALREADY_SCANNED;
        }

        long started = System.nanoTime();
        var segments = documentRepository.findChunks(userSeq, resourceSeq, state.versionNumber()).stream()
                                         .map(c -> new TextSegment(c.charStart(), c.content(), c.pageNo()))
                                         .toList();
        var report = detector.detect(segments);
        PiiLevel level = report.level(lowThreshold);
        scanRepository.save(new PiiScan(state.contentKey(), userSeq, resourceSeq, level, report.counts(), report.firstPage(),
                                        state.truncated(), PiiDetector.VERSION, Instant.now()));
        metrics.scanned(level, report.counts(), Duration.ofNanos(System.nanoTime() - started));
        return Outcome.valueOf(level.name());
    }
}
