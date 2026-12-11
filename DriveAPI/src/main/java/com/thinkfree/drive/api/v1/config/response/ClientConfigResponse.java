package com.thinkfree.drive.api.v1.config.response;

public record ClientConfigResponse(
    Boolean intellectStatus,
    Boolean officeStatus,
    Boolean shareStatus,
    int tenantCount,
    // 문서 AI(AI 요약 등) — 서버에서 켜져 있고 이 테넌트가 사용으로 설정했을 때만 true
    boolean documentAiStatus
) {
}
