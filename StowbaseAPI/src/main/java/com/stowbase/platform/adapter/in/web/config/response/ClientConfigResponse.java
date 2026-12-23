package com.stowbase.platform.adapter.in.web.config.response;

public record ClientConfigResponse(
        Boolean intellectStatus,
        Boolean officeStatus,
        Boolean shareStatus,
        int tenantCount,
        // 문서 AI(AI 요약 등) — 서버에서 켜져 있고 이 테넌트가 사용으로 설정했을 때만 true
        boolean documentAiStatus,
        // AI 어시스턴트 자연어 파일 찾기 — 문서 AI 가 켜져 있고 서버 토글(stowbase.document.assistant.search.enabled)도 켜졌을 때만 true
        boolean assistantSearchStatus) {}
