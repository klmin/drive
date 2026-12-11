package com.thinkfree.drive.api.v1.admin.documentai.response;

import com.thinkfree.drive.docai.model.DocumentIndexStatus;

import java.util.Map;

/**
 * @param available 서버에서 문서 AI 가 켜져 있는지(drive.document.enabled) — false 면 테넌트 설정과 상관없이 동작하지 않는다
 * @param enabled   이 테넌트의 opt-in
 * @param documents 상태별 파일 수(available 일 때만)
 */
public record DocumentAiStatusResponse(boolean available, boolean enabled, Map<DocumentIndexStatus, Long> documents) {
}
