package com.stowbase.content.docai.qa;

import static org.assertj.core.api.Assertions.assertThat;

import com.stowbase.content.docai.extract.Chunker;
import com.stowbase.content.docai.extract.ExtractedText;
import com.stowbase.content.docai.qa.RetrievalEvalSet.Answer;
import com.stowbase.content.docai.qa.RetrievalEvalSet.Doc;
import com.stowbase.content.docai.qa.RetrievalEvalSet.Question;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** 시험 세트 자체의 검사 — 문서를 고치다 정답 문장이 사라지면 적중률이 조용히 틀어진다. 외부 호출이 없어 늘 돈다 */
class RetrievalEvalSetTest {

    private final RetrievalEvalSet set = RetrievalEvalSet.load();
    private final Map<String, Doc> docs = set.docs().stream().collect(Collectors.toMap(Doc::id, Function.identity()));

    @Test
    void 정답_문장은_그_문서에_한_번만_나오고_한_청크에_온전히_들어_있다() {
        var chunker = new Chunker(800, 100);
        for (Question question : set.questions()) {
            for (var answer : question.answers()) {
                assertThat(docs).as(question.id()).containsKey(answer.doc());
                String text = docs.get(answer.doc()).text();
                assertThat(text.split(Pattern.quote(answer.text()), -1))
                        .as("%s '%s'", question.id(), answer.text())
                        .hasSize(2);
                assertThat(chunker.split(ExtractedText.plain(text, false)))
                        .as("%s '%s'", question.id(), answer.text())
                        .anyMatch(chunk -> chunk.content().contains(answer.text()));
            }
        }
    }

    @Test
    void 답이_없는_종류만_정답이_비어_있고_id_는_겹치지_않는다() {
        assertThat(set.questions())
                .allSatisfy(q ->
                        assertThat(q.answers().isEmpty()).as(q.id()).isEqualTo(RetrievalEvalSet.NONE.equals(q.kind())));
        assertThat(set.questions()).extracting(Question::id).doesNotHaveDuplicates();
    }

    @Test
    void 종류는_이름이_뜻하는_대로다() {
        var chunker = new Chunker(800, 100);
        assertThat(set.questions())
                .extracting(Question::kind)
                .containsOnly("keyword", "paraphrase", "deep", "similar", "code", "multi", RetrievalEvalSet.NONE);
        assertThat(set.questions())
                .filteredOn(q -> "multi".equals(q.kind()))
                .allSatisfy(
                        q -> assertThat(q.answers().stream().map(Answer::doc).distinct())
                                .as(q.id())
                                .hasSizeGreaterThan(1));
        assertThat(set.questions())
                .filteredOn(q -> "deep".equals(q.kind()))
                .flatExtracting(Question::answers)
                .allSatisfy(answer -> assertThat(chunker.split(ExtractedText.plain(
                                        docs.get(answer.doc()).text(), false))
                                .getFirst()
                                .content())
                        .as(answer.toString())
                        .doesNotContain(answer.text()));
    }

    @Test
    void 같은_분야의_다른_문서끼리_질문을_둘씩_잇는다() {
        var content = ExtractedText.plain("글", false);
        var paired = new RetrievalEvalSet(
                        List.of(
                                new Doc("a", "a", "law", content),
                                new Doc("b", "b", "law", content),
                                new Doc("c", "c", "public", content)),
                        List.of(
                                question("1", "text", "a"),
                                question("2", "text", "a"),
                                question("3", "text", "b"),
                                question("4", RetrievalEvalSet.NO_TEXT, "b"),
                                question("5", "text", "c")))
                .paired();

        assertThat(paired.questions()).extracting(Question::id).containsExactly("1+3", "3+2", "2+3");
        assertThat(paired.questions().getFirst().q()).isEqualTo("q1 그리고 q3");
        assertThat(paired.questions().getFirst().answers())
                .extracting(Answer::doc)
                .containsExactly("a", "b");
    }

    private static Question question(String id, String kind, String doc) {
        return new Question(id, kind, "q" + id, List.of(new Answer(doc, null, 1)));
    }

    @Test
    void 잡음_문서에는_정답이_없고_늘_같게_만들어진다() {
        List<Doc> noise = RetrievalEvalSet.noise(300);

        assertThat(noise).isEqualTo(RetrievalEvalSet.noise(300));
        for (Question question : set.questions()) {
            for (var answer : question.answers()) {
                assertThat(noise).noneMatch(doc -> doc.text().contains(answer.text()));
            }
        }
    }
}
