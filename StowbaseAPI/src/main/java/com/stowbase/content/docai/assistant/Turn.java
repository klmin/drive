package com.stowbase.content.docai.assistant;

import com.stowbase.content.docai.assistant.route.AssistantRouter;
import com.stowbase.content.docai.assistant.search.FileHit;
import com.stowbase.content.docai.assistant.search.FileSearchCriteria;
import com.stowbase.content.docai.qa.QaAnswer;
import com.stowbase.content.docai.qa.QaSource;
import com.stowbase.content.docai.qa.QaStatus;
import com.stowbase.content.docai.qa.QaTurn;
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
public record Turn(
        long turnSeq,
        String question,
        String searchQuestion,
        QaStatus status,
        String answer,
        List<QaSource> sources,
        String model,
        FileSearchCriteria criteria,
        List<FileHit> files,
        Instant createdAt) {

    public Turn {
        sources = sources == null ? List.of() : List.copyOf(sources);
        files = files == null ? List.of() : List.copyOf(files);
    }

    static Turn answered(String question, QaAnswer answer, Instant now) {
        return new Turn(
                0,
                question,
                answer.searchQuestion(),
                answer.status(),
                answer.answer(),
                answer.sources(),
                answer.model(),
                null,
                List.of(),
                now);
    }

    static Turn found(String question, FileSearchCriteria criteria, List<FileHit> files, String model, Instant now) {
        return new Turn(0, question, criteria.summary(), QaStatus.FILES, null, List.of(), model, criteria, files, now);
    }

    Turn withSeq(long seq) {
        return new Turn(seq, question, searchQuestion, status, answer, sources, model, criteria, files, createdAt);
    }

    /** 칩 재검색 턴은 질문이 비어 있다 — 제목·맥락에는 조건 요약을 쓴다 */
    String displayQuestion() {
        return question.isBlank() ? searchQuestion : question;
    }

    /** 다음 턴의 맥락 — 찾기 턴은 파일 이름 없이 조건 요약과 건수만 */
    QaTurn toQaTurn() {
        if (status == QaStatus.FILES) {
            return new QaTurn(
                    displayQuestion(),
                    AssistantRouter.FILE_SEARCH_MARK + criteria.summary() + " -> " + files.size() + " files]");
        }
        return new QaTurn(question, answer);
    }
}
