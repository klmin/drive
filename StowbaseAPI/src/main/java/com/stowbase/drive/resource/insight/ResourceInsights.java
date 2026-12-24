package com.stowbase.drive.resource.insight;

import com.stowbase.drive.partition.PartitionKey;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;

/**
 * 파일의 지금 내용을 분석한 결과 — 목록·상세에 붙인다. 내용을 분석하는 모듈이 구현한다.
 * 결과가 없거나(분석 전) 보는 사람의 테넌트가 기능을 껐으면 비어 있다. 보기 권한은 부르는 쪽이 확인한다.
 */
public interface ResourceInsights {

    Map<PartitionKey, MalwareScanStatus> malwareStatuses(Collection<PartitionKey> files);

    /** 표시할 등급(LOW·HIGH)만 */
    Map<PartitionKey, PiiLevel> piiLevels(Collection<PartitionKey> files);

    Optional<PiiFinding> piiFinding(PartitionKey file);

    Optional<DocumentLabels> labels(PartitionKey file);
}
