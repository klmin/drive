package com.stowbase.content.docai.qa;

import java.util.List;

/** 답변 생성 포트 — 근거만으로 답하고 [n] 으로 인용한다. 앞선 대화는 지칭("그 파일")을 풀기 위한 맥락일 뿐 근거가 아니다 */
public interface DocumentAnswerer {

    /** @param history 앞선 턴(오래된 것부터, 비면 첫 질문) */
    AnswerResult answer(String question, List<QaTurn> history, List<Evidence> evidences);
}
