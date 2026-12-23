package com.thinkfree.drive.docai.qa;

import com.thinkfree.drive.partition.PartitionKey;

import java.util.List;

/**
 * 질문 하나 — 범위와 앞선 대화를 함께 받는다(ai-assistant.md §1).
 *
 * @param scope   질문 범위(폴더·파일) — 비면 볼 수 있는 문서 전체. 지금 볼 수 없는 리소스는 빠진다
 * @param history 앞선 턴(오래된 것부터) — 비면 첫 질문
 * @param searchQuestion 이미 풀어 쓴 독립 질문(어시스턴트 라우터가 만든 것) — 있으면 재작성을 건너뛰고 이것으로 근거를 찾는다
 */
public record QaQuery(String question, List<PartitionKey> scope, List<QaTurn> history, String searchQuestion) {

    public QaQuery {
        scope = List.copyOf(scope);
        history = List.copyOf(history);
    }

    public QaQuery(String question, List<PartitionKey> scope, List<QaTurn> history) {
        this(question, scope, history, null);
    }

    public static QaQuery of(String question) {
        return new QaQuery(question, List.of(), List.of());
    }
}
