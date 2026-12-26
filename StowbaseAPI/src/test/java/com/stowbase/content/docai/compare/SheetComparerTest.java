package com.stowbase.content.docai.compare;

import static org.assertj.core.api.Assertions.assertThat;

import com.stowbase.content.docai.compare.SheetChange.RowChange;
import com.stowbase.content.docai.compare.TextChange.Segment;
import com.stowbase.content.docai.compare.TextChange.Type;
import com.stowbase.content.docai.compare.Workbook.Row;
import com.stowbase.content.docai.compare.Workbook.Sheet;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class SheetComparerTest {

    private static final String[] SALES = {
        "이름|지역|1월|2월", "김하나|서울|100|110", "이두리|부산|200|210", "박세찬|대구|300|310", "최네모|서울|400|410"
    };

    private final SheetComparer comparer = new SheetComparer(500, 200_000);

    @Test
    void 바뀐_칸의_주소와_앞뒤_값을_주고_그대로인_앞쪽_칸으로_행을_알린다() {
        var after = SALES.clone();
        after[2] = "이두리|부산|250|";

        assertThat(rows(SALES, after)).containsExactly("3→3 A=이두리 B=부산 C=[-200-]{+250+} D=[-210-]");
    }

    @Test
    void 행을_끼워_넣거나_지워도_뒤의_행은_변경이_아니다() {
        String[] after = {SALES[0], "정다섯|광주|1|2", SALES[1], SALES[2], SALES[4]};

        assertThat(rows(SALES, after))
                .containsExactly(
                        "null→2 A={+정다섯+} B={+광주+} C={+1+} D={+2+}", "4→null A=[-박세찬-] B=[-대구-] C=[-300-] D=[-310-]");
    }

    @Test
    void 끼워_넣은_행_옆에서_고친_행은_닮은_행과_짝짓는다() {
        String[] after = {SALES[0], SALES[1], "정다섯|광주|1|2", "이두리|부산|200|999", SALES[3], SALES[4]};

        assertThat(rows(SALES, after))
                .containsExactly("null→3 A={+정다섯+} B={+광주+} C={+1+} D={+2+}", "3→4 A=이두리 B=부산 C=200 D=[-210-]{+999+}");
    }

    @Test
    void 가운데에_열을_끼워_넣으면_열_하나와_따로_고친_칸만_나온다() {
        String[] after = {
            "이름|직급|지역|1월|2월", "김하나|대리|서울|100|110", "이두리|과장|부산|200|999", "박세찬|사원|대구|300|310", "최네모|부장|서울|400|410"
        };
        var change = only(SALES, after);

        assertThat(change.columns()).containsExactly(new SheetChange.ColumnChange(Type.INSERTED, "B", "직급", 5));
        assertThat(render(change.rows())).containsExactly("3→3 A=이두리 C=부산 D=200 E=[-210-]{+999+}");

        var back = only(after, SALES);
        assertThat(back.columns()).containsExactly(new SheetChange.ColumnChange(Type.DELETED, "B", "직급", 5));
        assertThat(render(back.rows())).containsExactly("3→3 A=이두리 B=부산 C=200 D=[-999-]{+210+}");
    }

    @Test
    void 끝에_열을_더하면_행마다_늘어놓지_않는다() {
        var after = IntStream.range(0, SALES.length)
                .mapToObj(i -> SALES[i] + "|" + (i == 0 ? "3월" : i))
                .toArray(String[]::new);
        var change = only(SALES, after);

        assertThat(change.columns()).containsExactly(new SheetChange.ColumnChange(Type.INSERTED, "E", "3월", 5));
        assertThat(change.rows()).isEmpty();
    }

    @Test
    void 열을_통째로_갈아치우면_지운_칸을_행에_다시_늘어놓지_않는다() {
        var change = only(new String[] {"가", "나", "다"}, new String[] {"|1", "|2", "|3"});

        assertThat(change.columns())
                .containsExactly(
                        new SheetChange.ColumnChange(Type.DELETED, "A", "가", 3),
                        new SheetChange.ColumnChange(Type.INSERTED, "B", "1", 3));
        assertThat(change.rows()).isEmpty();
    }

    @Test
    void 마지막_열_앞에_끼우거나_지워도_뒤로_밀린_열은_변경이_아니다() {
        var before = IntStream.range(0, 6)
                .mapToObj(r ->
                        IntStream.range(0, 10).mapToObj(c -> "v" + r + "-" + c).collect(Collectors.joining("|")))
                .toArray(String[]::new);
        var after = IntStream.range(0, 6)
                .mapToObj(r -> before[r].replace("|v" + r + "-9", "|담당" + r + "|v" + r + "-9"))
                .toArray(String[]::new);

        var change = only(before, after);
        assertThat(change.columns()).containsExactly(new SheetChange.ColumnChange(Type.INSERTED, "J", "담당0", 6));
        assertThat(change.rows()).isEmpty();

        var back = only(after, before);
        assertThat(back.columns()).containsExactly(new SheetChange.ColumnChange(Type.DELETED, "J", "담당0", 6));
        assertThat(back.rows()).isEmpty();
    }

    @Test
    void 새_열의_값_하나가_우연히_같다고_열이_밀렸다고_하지_않는다() {
        var change = only(new String[] {"a|1", "b|2", "c|3", "d|4"}, new String[] {"a|5|1", "b|6|x", "c|7|y", "d|8|z"});

        assertThat(change.columns()).containsExactly(new SheetChange.ColumnChange(Type.INSERTED, "C", "1", 4));
        assertThat(change.rows()).hasSize(4);
    }

    @Test
    void 칸이_너무_많으면_뒤쪽을_빼고_알린다() {
        var rows = IntStream.range(0, 200).mapToObj(r -> "1|".repeat(50) + r).toArray(String[]::new);

        var result = comparer.compare(book(sheet("s")), book(sheet("s", rows)));

        assertThat(result.more()).isTrue();
        assertThat(result.sheets().getFirst().rows().stream()
                        .mapToInt(row -> row.cells().size())
                        .sum())
                .isEqualTo(SheetComparer.MAX_CELLS);
    }

    @Test
    void 빈_열의_한_칸만_채우면_칸으로_보여_준다() {
        var after = SALES.clone();
        after[1] += "|메모";
        var change = only(SALES, after);

        assertThat(change.columns()).isEmpty();
        assertThat(render(change.rows())).containsExactly("2→2 A=김하나 B=서울 C=100 D=110 E={+메모+}");
    }

    @Test
    void 띄어쓰기와_자모로_풀어_적은_한글과_빈_행은_변경이_아니다() {
        assertThat(comparer.compare(
                                book(sheet("s", "가 나", "", "다")),
                                book(sheet(
                                        "s",
                                        "가\n나",
                                        java.text.Normalizer.normalize("다", java.text.Normalizer.Form.NFD))))
                        .sheets())
                .isEmpty();
    }

    @Test
    void 긴_글은_바뀐_낱말만_표시한다() {
        assertThat(rows(new String[] {"계약 금액은 100만원으로 한다"}, new String[] {"계약 금액은 200만원으로 한다"}))
                .containsExactly("1→1 A=계약 금액은 [-100만원으로 -]{+200만원으로 +}한다");
    }

    @Test
    void 시트를_더하고_지우고_이름만_바꾼_것을_가린다() {
        var result = comparer.compare(
                book(sheet("그대로", "가"), sheet("옛 이름", SALES), sheet("지움", "나")),
                book(sheet("새 이름", SALES), sheet("그대로", "가"), sheet("더함", "다")));

        assertThat(result.sheets())
                .extracting(SheetChange::name, SheetChange::previousName, SheetChange::type)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("새 이름", "옛 이름", Type.EQUAL),
                        org.assertj.core.groups.Tuple.tuple("더함", null, Type.INSERTED),
                        org.assertj.core.groups.Tuple.tuple("지움", null, Type.DELETED));
        assertThat(result.sheets().getFirst().rows()).isEmpty();
        assertThat(render(result.sheets().get(1).rows())).containsExactly("null→1 A={+다+}");
    }

    @Test
    void 빈_시트를_채우면_모두_더한_행이다() {
        var change = comparer.compare(book(sheet("s")), book(sheet("s", SALES)))
                .sheets()
                .getFirst();

        assertThat(change.type()).isEqualTo(Type.EQUAL);
        assertThat(change.columns()).isEmpty();
        assertThat(change.rows()).hasSize(5).allMatch(row -> row.beforeRow() == null);
    }

    @Test
    void 상한을_넘으면_뒤쪽을_빼고_알린다() {
        var before = book(sheet("s", "가", "나", "다"));
        var after = book(sheet("s", "1", "2", "3"));

        var few = new SheetComparer(2, 1_000).compare(before, after);
        assertThat(few.sheets().getFirst().rows()).hasSize(2);
        assertThat(few.more()).isTrue();

        var small = new SheetComparer(100, 3).compare(before, after);
        assertThat(small.more()).isTrue();
        assertThat(small.sheets().toString()).doesNotContain("다");

        assertThat(new SheetComparer(3, 6).compare(before, after).more()).isFalse();
    }

    @Test
    void 통째로_바뀐_큰_시트도_금방_끝난다() {
        var before =
                IntStream.range(0, 50_000).mapToObj(i -> "a" + i + "|같음|b" + i).toArray(String[]::new);
        var after =
                IntStream.range(0, 50_000).mapToObj(i -> "c" + i + "|같음|d" + i).toArray(String[]::new);
        long started = System.nanoTime();

        var result = comparer.compare(book(sheet("s", before)), book(sheet("s", after)));

        assertThat(result.more()).isTrue();
        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(10));
    }

    @Test
    void 요약에는_칸마다_주소를_붙인다() {
        var after = SALES.clone();
        after[2] = "이두리|부산|250|210";

        assertThat(only(SALES, after).toText())
                .singleElement()
                .satisfies(change -> assertThat(text(change.segments()))
                        .isEqualTo("s!A3: 이두리\ns!B3: 부산\ns!C3: [-200-]{+250+}\ns!D3: 210\n"));
    }

    private List<String> rows(String[] before, String[] after) {
        return render(only(before, after).rows());
    }

    private SheetChange only(String[] before, String[] after) {
        var sheets = comparer.compare(book(sheet("s", before)), book(sheet("s", after)))
                .sheets();
        assertThat(sheets).hasSize(1);
        return sheets.getFirst();
    }

    private static Workbook book(Sheet... sheets) {
        return new Workbook(List.of(sheets), false);
    }

    private static Sheet sheet(String name, String... lines) {
        var rows = new ArrayList<Row>();
        for (int i = 0; i < lines.length; i++) {
            var cells = new TreeMap<Integer, String>();
            var values = lines[i].split("\\|");
            for (int c = 0; c < values.length; c++) {
                if (!values[c].isEmpty()) {
                    cells.put(c, values[c]);
                }
            }
            if (!cells.isEmpty()) {
                rows.add(new Row(i + 1, cells));
            }
        }
        return new Sheet(name, rows);
    }

    private static List<String> render(List<RowChange> rows) {
        return rows.stream()
                .map(row -> row.beforeRow() + "→" + row.afterRow() + " "
                        + row.cells().stream()
                                .map(cell -> cell.column() + "=" + text(cell.segments()))
                                .collect(Collectors.joining(" ")))
                .toList();
    }

    private static String text(List<Segment> segments) {
        return segments.stream()
                .map(s -> switch (s.type()) {
                    case EQUAL -> s.text();
                    case DELETED -> "[-" + s.text() + "-]";
                    case INSERTED -> "{+" + s.text() + "+}";
                })
                .collect(Collectors.joining());
    }
}
