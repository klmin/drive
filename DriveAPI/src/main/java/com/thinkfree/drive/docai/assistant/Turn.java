package com.thinkfree.drive.docai.assistant;

import com.thinkfree.drive.docai.assistant.search.FileHit;
import com.thinkfree.drive.docai.assistant.search.FileSearchCriteria;
import com.thinkfree.drive.docai.qa.QaAnswer;
import com.thinkfree.drive.docai.qa.QaSource;
import com.thinkfree.drive.docai.qa.QaStatus;
import com.thinkfree.drive.docai.qa.QaTurn;

import java.time.Instant;
import java.util.List;

/**
 * tb_ai_turn 한 행 — 질문 + 답변(묻기) 또는 질문 + 파일 목록(찾기).
 *
 * @param turnSeq  저장 전이면 0
 * @param sources  답변이 인용한 출처(저장 시점 스냅숏)
 * @param criteria 찾기 턴의 해석된 조건 — 묻기 턴은 null
 * @param files    찾기 결과 첫 페이지(저장 시점 스냅숏)
 */
public record Turn(long turnSeq, String question, String searchQuestion, QaStatus status, String answer, List<QaSource> sources, String model,
                   FileSearchCriteria criteria, List<FileHit> files, Instant createdAt) {

    public Turn {
        sources = sources == null ? List.of() : List.copyOf(sources);
        files = files == null ? List.of() : List.copyOf(files);
    }

    static Turn answered(String question, QaAnswer answer, Instant now) {
        return new Turn(0, question, answer.searchQuestion(), answer.status(), answer.answer(), answer.sources(), answer.model(), null, List.of(), now);
    }

    static Turn found(String question, FileSearchCriteria criteria, List<FileHit> files, String model, Instant now) {
        return new Turn(0, question, criteria.summary(), QaStatus.FILES, null, List.of(), model, criteria, files, now);
    }

    Turn withSeq(long seq) {
        return new Turn(seq, question, searchQuestion, status, answer, sources, model, criteria, files, createdAt);
    }

    /** 다음 턴의 맥락 — 찾기 턴은 파일 이름 없이 조건 요약과 건수만 */
    QaTurn toQaTurn() {
        if (status == QaStatus.FILES) {
            return new QaTurn(question, "[file search: " + criteria.summary() + " -> " + files.size() + " files]");
        }
        return new QaTurn(question, answer);
    }
}
