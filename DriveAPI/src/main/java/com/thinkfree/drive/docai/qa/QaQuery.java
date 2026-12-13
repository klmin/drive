package com.thinkfree.drive.docai.qa;

import com.thinkfree.drive.partition.PartitionKey;

import java.util.List;

/**
 * 질문 하나 — 범위와 앞선 대화를 함께 받는다(ai-assistant.md §1).
 *
 * @param scope   질문 범위(폴더·파일) — 비면 볼 수 있는 문서 전체. 지금 볼 수 없는 리소스는 빠진다
 * @param history 앞선 턴(오래된 것부터) — 비면 첫 질문
 */
public record QaQuery(String question, List<PartitionKey> scope, List<QaTurn> history) {

    public QaQuery {
        scope = List.copyOf(scope);
        history = List.copyOf(history);
    }

    public static QaQuery of(String question) {
        return new QaQuery(question, List.of(), List.of());
    }
}
