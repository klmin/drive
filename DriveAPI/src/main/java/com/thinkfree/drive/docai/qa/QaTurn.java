package com.thinkfree.drive.docai.qa;

/**
 * 앞선 대화 한 턴 — 후속 질문 재작성과 답변 맥락에 쓴다.
 *
 * @param answer 답변(근거가 없던 턴이면 null)
 */
public record QaTurn(String question, String answer) {
}
