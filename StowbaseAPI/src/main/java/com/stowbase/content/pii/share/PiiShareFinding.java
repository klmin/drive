package com.stowbase.content.pii.share;

import com.stowbase.content.pii.share.PiiExposureRepository.HighRiskFile;
import com.stowbase.drive.resource.insight.PiiType;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * 확인 창·차단 안내에 쓰는 요약(응답 errors, 감사 로그 값). 값(번호)은 담지 않는다 — 저장한 적도 없다.
 *
 * @param scope     새로 열리는 노출
 * @param highFiles 고위험 파일 수(폴더면 하위 전체, {@link PiiExposureRepository#MAX_FILES} 에서 멈춘다)
 * @param counts    유형별 건수 합
 * @param files     안내용 파일 이름 몇 개
 */
public record PiiShareFinding(PiiShareScope scope, int highFiles, Map<PiiType, Integer> counts, List<String> files) {

    static final int SAMPLE_FILES = 5;

    static PiiShareFinding of(PiiShareScope scope, List<HighRiskFile> high) {
        Map<PiiType, Integer> counts = new EnumMap<>(PiiType.class);
        high.forEach(f -> f.counts().forEach((type, n) -> counts.merge(type, n, Integer::sum)));
        List<String> files =
                high.stream().limit(SAMPLE_FILES).map(HighRiskFile::name).toList();
        return new PiiShareFinding(scope, high.size(), counts, files);
    }
}
