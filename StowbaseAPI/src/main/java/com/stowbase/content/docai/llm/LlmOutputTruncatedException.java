package com.stowbase.content.docai.llm;

/** 응답이 출력 상한에 걸려 잘렸다 — 다시 불러도 같은 결과에 요금만 나가므로 컨슈머는 재시도하지 않는다(DocumentAiKafkaConfig) */
public class LlmOutputTruncatedException extends RuntimeException {

    public LlmOutputTruncatedException(String message) {
        super(message);
    }
}
