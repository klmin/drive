package com.thinkfree.drive.docai.assistant.route;

import com.thinkfree.drive.docai.llm.LlmUsage;
import com.thinkfree.drive.docai.qa.QaTurn;

import java.util.List;

/**
 * 의도 판단 + 검색 조건 추출 + 후속 질문 재작성을 한 번에(ai-assistant-nl-search.md §1-1). 실패하면 예외 — 호출하는 쪽이 묻기로 내려간다.
 */
public interface AssistantRouter {

    /** 항상 묻기(질문 그대로) — 외부 호출 없는 제공자(hash) */
    AssistantRouter NONE = (question, history) -> new Route.Ask(question, LlmUsage.NONE, null);

    /** @param history 앞선 턴(오래된 것부터, 이미 잘라 둔 것) */
    Route route(String question, List<QaTurn> history);
}
