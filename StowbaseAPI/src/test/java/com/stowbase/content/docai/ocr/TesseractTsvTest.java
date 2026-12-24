package com.stowbase.content.docai.ocr;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TesseractTsvTest {

    private static final String HEADER =
            "level\tpage_num\tblock_num\tpar_num\tline_num\tword_num\tleft\ttop\twidth\theight\tconf\ttext\n";

    @Test
    void 같은_줄은_붙이고_줄과_문단이_바뀌면_나눈다() {
        String tsv = HEADER
                + row(4, 1, 1, 1, "-1", "")
                + row(5, 1, 1, 1, "96.5", "계약")
                + row(5, 1, 1, 1, "90", "금액")
                + row(5, 1, 1, 2, "91", "100원")
                + row(5, 2, 1, 1, "92", "끝");

        assertThat(TesseractTsv.toText(tsv, "계약 금액\n100원\n\n끝\n", 30)).isEqualTo("계약 금액\n100원\n끝");
    }

    @Test
    void 확신이_낮은_낱말과_빈_낱말은_버린다() {
        String tsv = HEADER + row(5, 1, 1, 1, "29.9", "%#") + row(5, 1, 1, 1, "95", " ") + row(5, 1, 1, 1, "30", "A");

        assertThat(TesseractTsv.toText(tsv, "%#   A", 30)).isEqualTo("A");
    }

    @Test
    void 음절마다_나뉜_한글은_원본의_띄어쓰기대로_붙인다() {
        String tsv = HEADER
                + row(5, 1, 1, 1, "93", "계")
                + row(5, 1, 1, 1, "93", "약")
                + row(5, 1, 1, 1, "96", "을")
                + row(5, 1, 1, 1, "93", "체")
                + row(5, 1, 1, 1, "93", "결")
                + row(5, 1, 1, 1, "96", "한다.");

        assertThat(TesseractTsv.toText(tsv, "계약을   체결한다.\n", 30)).isEqualTo("계약을 체결한다.");
    }

    @Test
    void 버린_낱말의_앞뒤는_붙이지_않는다() {
        String tsv = HEADER
                + row(5, 1, 1, 1, "93", "900101-")
                + row(5, 1, 1, 1, "10", "ㅁ")
                + row(5, 1, 1, 1, "93", "1234567");

        assertThat(TesseractTsv.toText(tsv, "900101-ㅁ1234567", 30)).isEqualTo("900101- 1234567");
    }

    @Test
    void 두_출력이_어긋나면_어긋난_낱말만_띄우고_이어서_맞춘다() {
        String tsv = HEADER
                + row(5, 1, 1, 1, "93", "가")
                + row(5, 1, 1, 1, "93", "X")
                + row(5, 1, 1, 1, "93", "나")
                + row(5, 1, 1, 1, "93", "다");

        assertThat(TesseractTsv.toText(tsv, "가나다", 30)).isEqualTo("가 X 나다");
    }

    @Test
    void 글자가_없으면_빈_본문이다() {
        assertThat(TesseractTsv.toText(HEADER, "\f", 30)).isEmpty();
    }

    private static String row(int level, int block, int paragraph, int line, String confidence, String text) {
        return "%d\t1\t%d\t%d\t%d\t1\t0\t0\t1\t1\t%s\t%s\n".formatted(level, block, paragraph, line, confidence, text);
    }
}
