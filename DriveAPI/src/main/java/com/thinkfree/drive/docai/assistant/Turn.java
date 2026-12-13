package com.thinkfree.drive.docai.assistant;

import com.thinkfree.drive.docai.qa.QaSource;
import com.thinkfree.drive.docai.qa.QaStatus;
import com.thinkfree.drive.docai.qa.QaTurn;

import java.time.Instant;
import java.util.List;

/**
 * tb_ai_turn 한 행 — 질문 + 답변.
 *
 * @param sources 답변이 인용한 출처(저장 시점 스냅숏)
 */
public record Turn(long turnSeq, String question, String searchQuestion, QaStatus status, String answer, List<QaSource> sources, String model,
                   Instant createdAt) {

    public Turn {
        sources = List.copyOf(sources);
    }

    QaTurn toQaTurn() {
        return new QaTurn(question, answer);
    }
}
