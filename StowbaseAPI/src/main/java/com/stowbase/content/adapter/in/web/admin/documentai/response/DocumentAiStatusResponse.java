package com.stowbase.content.adapter.in.web.admin.documentai.response;

import com.stowbase.content.docai.model.DocumentIndexStatus;
import java.util.Map;

/**
 * @param llmAvailable 서버에 LLM·임베딩 제공자가 있는지 — false 면 본문 검색만 되고 요약·유사 문서·Q&A 는 없다
 * @param enabled   이 테넌트의 opt-in
 * @param documents 상태별 파일 수
 */
public record DocumentAiStatusResponse(
        boolean llmAvailable, boolean enabled, Map<DocumentIndexStatus, Long> documents) {}
