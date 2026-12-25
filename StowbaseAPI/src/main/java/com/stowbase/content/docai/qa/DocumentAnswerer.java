package com.stowbase.content.docai.qa;

import java.util.List;
import java.util.function.Consumer;

/** 답변 생성 포트 — 근거만으로 답하고 [n] 으로 인용한다. 앞선 대화는 지칭("그 파일")을 풀기 위한 맥락일 뿐 근거가 아니다 */
public interface DocumentAnswerer {

    /** @param history 앞선 턴(오래된 것부터, 비면 첫 질문) */
    AnswerResult answer(String question, List<QaTurn> history, List<Evidence> evidences);

    /**
     * 만들어지는 대로 {@code onText} 에 조각을 흘린다. 돌려주는 답이 최종이다 — 도중에 실패하면 이미 흘린 조각은 버릴 답이다.
     * 흘려 줄 수 없는 구현은 다 만든 답을 한 번에 준다.
     */
    default AnswerResult answer(
            String question, List<QaTurn> history, List<Evidence> evidences, Consumer<String> onText) {
        AnswerResult result = answer(question, history, evidences);
        onText.accept(result.answer());
        return result;
    }
}
