package com.thinkfree.drive.docai.qa;

import com.thinkfree.drive.docai.llm.LlmUsage;

import java.util.List;

/**
 * 후속 질문 재작성 포트 — "그거 언제까지야?" 를 대화 맥락으로 "A사 계약서의 납기일은?" 처럼 검색할 수 있는 독립 질문으로 바꾼다.
 * 검색은 질문 낱말로 하므로 대명사·생략이 남아 있으면 근거를 못 찾는다.
 */
public interface QuestionCondenser {

    /** 재작성하지 않는다(hash 제공자 — 외부 호출 없음) */
    QuestionCondenser NONE = (question, history) -> new Condensed(question, LlmUsage.NONE);

    /** @param history 앞선 턴(비어 있지 않다) */
    Condensed condense(String question, List<QaTurn> history);

    record Condensed(String question, LlmUsage usage) {
    }
}
