package com.thinkfree.drive.pii.query;

import com.thinkfree.drive.docai.config.DocumentAiProperty;
import com.thinkfree.drive.global.security.TenantContext;
import com.thinkfree.drive.partition.PartitionKey;
import com.thinkfree.drive.pii.detect.PiiLevel;
import com.thinkfree.drive.pii.policy.PiiTenantPolicy;
import com.thinkfree.drive.pii.query.PiiQueryRepository.Finding;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * 목록·상세에 붙일 탐지 결과 — 서버가 탐지하지 않거나 보는 사람의 테넌트가 탐지를 꺼 두었으면 묻지 않는다.
 * 목록은 표시할 등급(LOW·HIGH)만, 결과가 없거나 NONE 인 파일은 빠진다.
 */
@Component
@RequiredArgsConstructor
public class PiiStatusLookup {

    private final DocumentAiProperty documentAiProperty;
    private final PiiTenantPolicy tenantPolicy;
    private final PiiQueryRepository queryRepository;

    public Map<PartitionKey, PiiLevel> currentLevels(Collection<PartitionKey> files) {
        if (files.isEmpty() || !active()) {
            return Map.of();
        }
        var levels = new HashMap<>(queryRepository.findCurrentLevels(files));
        levels.values().removeIf(level -> level == PiiLevel.NONE);
        return levels;
    }

    public Optional<Finding> current(PartitionKey file) {
        return active() ? queryRepository.findCurrent(file) : Optional.empty();
    }

    private boolean active() {
        return documentAiProperty.enabled() && tenantPolicy.isEnabled(TenantContext.get());
    }
}
