package com.stowbase.content.docai.compare;

import static org.assertj.core.api.Assertions.assertThat;

import com.stowbase.content.docai.compare.TextChange.Segment;
import com.stowbase.content.docai.compare.TextChange.Type;
import java.text.Normalizer;
import java.time.Duration;
import java.util.List;
import java.util.Random;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class TextComparerTest {

    private final TextComparer comparer = new TextComparer(500, 200_000);

    @Test
    void 바뀐_낱말만_표시하고_앞뒤_글을_붙인다() {
        var changes = comparer.compare("제1조 목적\n계약 금액은 100만원으로 한다.\n제3조 기타", "제1조 목적\n계약 금액은 200만원으로 한다.\n제3조 기타")
                .changes();

        assertThat(changes).hasSize(1);
        assertThat(changes.getFirst().segments())
                .containsExactly(
                        new Segment(Type.EQUAL, "제1조 목적\n계약 금액은 "),
                        new Segment(Type.DELETED, "100만원으로 "),
                        new Segment(Type.INSERTED, "200만원으로 "),
                        new Segment(Type.EQUAL, "한다.\n제3조 기타\n"));
    }

    @Test
    void 추가하거나_지운_줄() {
        assertThat(texts(comparer.compare("가\n다", "가\n나\n다"), Type.INSERTED)).containsExactly("나\n");
        assertThat(texts(comparer.compare("가\n나\n다", "가\n다"), Type.DELETED)).containsExactly("나\n");
        assertThat(texts(comparer.compare("", "새 글"), Type.INSERTED)).containsExactly("새 글\n");
        assertThat(texts(comparer.compare("옛 글", ""), Type.DELETED)).containsExactly("옛 글\n");
    }

    @Test
    void 띄어쓰기와_줄바꿈만_다르면_같다() {
        assertThat(comparer.compare("계약 기간은 일 년이다.\n\n끝", "계약  기간은 일\u00A0년이다.\r\n끝\n")
                        .changes())
                .isEmpty();
        // PDF — 쪽 폭이 바뀌면 줄이 낱말 가운데서도 갈린다
        assertThat(comparer.compare("이 계약은 양 당사자의 합의로 해\n지할 수 있다.", "이 계약은 양 당\n사자의 합의로 해지할 수\n있다.")
                        .changes())
                .isEmpty();
    }

    @Test
    void 자모로_풀어_적은_한글도_같은_글자로_본다() {
        String text = "계약서 본문";
        assertThat(comparer.compare(Normalizer.normalize(text, Normalizer.Form.NFD), text)
                        .changes())
                .isEmpty();
    }

    @Test
    void 줄이_다시_나뉜_문단에서도_바뀐_낱말만_찾는다() {
        var result = comparer.compare("임대인은 임차인에게 매월 말일까지\n관리비 내역을 알려야 한다.", "임대인은 임차인에게 매월\n초일까지 관리비 내역을\n알려야 한다.");

        assertThat(texts(result, Type.DELETED)).containsExactly("말일까지\n");
        assertThat(texts(result, Type.INSERTED)).containsExactly("초일까지 ");
    }

    @Test
    void 멀리_떨어진_변경은_따로_묶는다() {
        String middle = IntStream.range(0, 100).mapToObj(i -> "문장 " + i).collect(Collectors.joining("\n"));

        var changes = comparer.compare("처음\n" + middle + "\n끝", "첫머리\n" + middle + "\n마지막")
                .changes();

        assertThat(changes).hasSize(2);
        assertThat(changes)
                .allSatisfy(change -> assertThat(change.segments())
                        .filteredOn(s -> s.type() == Type.EQUAL)
                        .allSatisfy(s -> assertThat(s.text().length()).isLessThanOrEqualTo(TextComparer.CONTEXT)));
    }

    @Test
    void 상한을_넘으면_뒤쪽을_빼고_알린다() {
        String middle = "같은 문장입니다. ".repeat(50);
        String before = "가\n" + middle + "\n나\n" + middle + "\n다";
        String after = "라\n" + middle + "\n마\n" + middle + "\n바";

        var byCount = new TextComparer(2, 200_000).compare(before, after);
        assertThat(byCount.changes()).hasSize(2);
        assertThat(byCount.more()).isTrue();

        var byChars = new TextComparer(500, 100).compare("", "글자 ".repeat(1000));
        assertThat(byChars.more()).isTrue();
        assertThat(String.join("", texts(byChars, Type.INSERTED))).hasSize(100);

        assertThat(comparer.compare(before, after).more()).isFalse();
    }

    @Test
    void 표에서_값이_옆_칸으로_옮겨가면_변경이다() {
        // 엑셀 — 한 줄에 칸이 탭으로 이어진다
        assertThat(comparer.compare("합계\t100\t\t", "합계\t\t100\t").changes()).hasSize(1);
        assertThat(comparer.compare("\t100", "100\t").changes()).hasSize(1);
        assertThat(comparer.compare("1\t23", "12\t3").changes()).hasSize(1);
        // 워드 — 칸마다 줄이 바뀐다
        assertThat(comparer.compare("1\n\t23\n\t", "12\n\t3\n\t").changes()).hasSize(1);

        assertThat(texts(comparer.compare("금액\t100\t원", "금액\t200\t원"), Type.INSERTED))
                .containsExactly("200 ");
    }

    @Test
    void 다_담지_못한_변경도_지운_글과_더한_글을_함께_보인다() {
        var result = new TextComparer(500, 100).compare("가".repeat(300), "나".repeat(300));

        assertThat(result.more()).isTrue();
        assertThat(texts(result, Type.DELETED)).containsExactly("가".repeat(50));
        assertThat(texts(result, Type.INSERTED)).containsExactly("나".repeat(50));
    }

    @Test
    void 결과에서_두_글을_되살릴_수_있다() {
        var random = new Random(11);
        for (int round = 0; round < 2000; round++) {
            String before = randomText(random);
            String after = randomText(random);

            var changes = comparer.compare(before, after).changes();

            if (changes.isEmpty()) {
                assertThat(key(before)).isEqualTo(key(after));
                continue;
            }
            assertThat(changes).hasSize(1); // 문맥보다 짧은 글이라 한 묶음이다
            assertThat(key(join(changes.getFirst(), Type.DELETED))).isEqualTo(key(before));
            assertThat(key(join(changes.getFirst(), Type.INSERTED))).isEqualTo(key(after));
        }
    }

    private static String randomText(Random random) {
        String[] parts = {"가", "나", "다라", " ", "\n", "\t"};
        return IntStream.range(0, random.nextInt(30))
                .mapToObj(i -> parts[random.nextInt(parts.length)])
                .collect(Collectors.joining());
    }

    private static String key(String text) {
        return text.lines()
                .map(String::stripTrailing)
                .collect(Collectors.joining())
                .replace(" ", "");
    }

    private static String join(TextChange change, Type side) {
        return change.segments().stream()
                .filter(s -> s.type() == Type.EQUAL || s.type() == side)
                .map(Segment::text)
                .collect(Collectors.joining());
    }

    @Test
    void 짝을_지은_구간은_두_목록에서_같고_순서가_맞다() {
        var random = new Random(7);
        for (int round = 0; round < 300; round++) {
            List<String> before = randomTokens(random, round % 12 + 1);
            List<String> after = randomTokens(random, round % 12 + 1);
            int b = 0;
            int a = 0;
            for (var match : SequenceDiff.matches(before, after)) {
                assertThat(match.beforeStart()).isGreaterThanOrEqualTo(b);
                assertThat(match.afterStart()).isGreaterThanOrEqualTo(a);
                b = match.beforeStart() + match.length();
                a = match.afterStart() + match.length();
                assertThat(before.subList(match.beforeStart(), b)).isEqualTo(after.subList(match.afterStart(), a));
            }
        }
    }

    @Test
    void 글자_수_상한까지_찬_서로_다른_문서도_제때_끝난다() {
        var random = new Random(1);
        assertFinishes(noise(random, 0.1), noise(random, 0.1));
        assertFinishes(noise(random, 1), noise(random, 1));
    }

    private void assertFinishes(String before, String after) {
        Assertions.assertTimeoutPreemptively(
                Duration.ofSeconds(30),
                () -> assertThat(comparer.compare(before, after).more()).isTrue());
    }

    /** 한 번만 나오는 낱말이 없어 기준점을 잡기 어려운 200만 자 */
    private static String noise(Random random, double lineBreaks) {
        var text = new StringBuilder();
        while (text.length() < 2_000_000) {
            text.append((char) ('가' + random.nextInt(50))).append(random.nextDouble() < lineBreaks ? '\n' : ' ');
        }
        return text.toString();
    }

    private static List<String> randomTokens(Random random, int variety) {
        return IntStream.range(0, random.nextInt(40))
                .mapToObj(i -> String.valueOf(random.nextInt(variety)))
                .toList();
    }

    private static List<String> texts(TextComparer.Result result, Type type) {
        return result.changes().stream()
                .flatMap(change -> change.segments().stream())
                .filter(segment -> segment.type() == type)
                .map(Segment::text)
                .toList();
    }
}
