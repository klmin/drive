package com.stowbase.content.docai.extract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class ChunkerTest {

    @Test
    void 짧은_본문은_청크_하나() {
        List<DocumentChunk> chunks = new Chunker(800, 100).split(ExtractedText.plain("  안녕하세요. 드라이브입니다.  ", false));

        assertThat(chunks).singleElement().satisfies(c -> {
            assertThat(c.chunkNo()).isZero();
            assertThat(c.content()).isEqualTo("안녕하세요. 드라이브입니다.");
            assertThat(c.pageNo()).isNull();
            assertThat(c.tokenCount()).isEqualTo(TokenEstimator.estimate(c.content()));
        });
    }

    @Test
    void 빈_본문은_청크_없음() {
        assertThat(new Chunker(10, 2).split(ExtractedText.plain(" \n\n ", false)))
                .isEmpty();
    }

    @Test
    void 예산_안에서_문단_경계로_자르고_뒤_청크가_앞_청크_끝을_겹친다() {
        String paragraph = IntStream.range(0, 30).mapToObj(i -> "word" + i).collect(Collectors.joining(" ")); // 약 45 토큰
        String text = paragraph + "\n\n" + paragraph + "\n\n" + paragraph;

        List<DocumentChunk> chunks = new Chunker(60, 10).split(ExtractedText.plain(text, false));

        assertThat(chunks).hasSizeGreaterThan(1);
        assertThat(chunks).allSatisfy(c -> assertThat(c.tokenCount()).isLessThanOrEqualTo(60));
        assertThat(chunks.getFirst().content()).isEqualTo(paragraph); // 문단 경계에서 끊긴다
        for (int i = 1; i < chunks.size(); i++) {
            assertThat(chunks.get(i).chunkNo()).isEqualTo(i);
            assertThat(chunks.get(i).charStart()).isLessThan(chunks.get(i - 1).charEnd()); // 겹침
            assertThat(chunks.get(i).charStart())
                    .isGreaterThan(chunks.get(i - 1).charStart()); // 진행
        }
        assertThat(chunks.getLast().charEnd()).isEqualTo(text.length());
    }

    @Test
    void 경계가_없는_한글_긴_본문도_예산_크기로_진행한다() {
        String text = "가".repeat(1000);

        List<DocumentChunk> chunks = new Chunker(100, 20).split(ExtractedText.plain(text, false));

        assertThat(chunks).allSatisfy(c -> assertThat(c.tokenCount()).isLessThanOrEqualTo(100));
        assertThat(chunks.getLast().charEnd()).isEqualTo(1000);
        assertThat(chunks.size()).isBetween(12, 13); // 1000 / (100 - 20)
    }

    @Test
    void 청크_페이지는_시작_위치의_페이지() {
        String text = "a".repeat(40) + " " + "b".repeat(40);
        ExtractedText extracted = new ExtractedText(text, List.of(0, 41), false);

        List<DocumentChunk> chunks = new Chunker(10, 0).split(extracted);

        assertThat(chunks.getFirst().pageNo()).isEqualTo(1);
        assertThat(chunks.getLast().pageNo()).isEqualTo(2);
    }

    @Test
    void 겹침이_크기보다_크면_거부() {
        assertThatThrownBy(() -> new Chunker(10, 10)).isInstanceOf(IllegalArgumentException.class);
    }
}
