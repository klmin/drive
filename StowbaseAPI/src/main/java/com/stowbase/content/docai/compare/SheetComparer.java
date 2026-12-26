package com.stowbase.content.docai.compare;

import com.stowbase.content.docai.compare.SheetChange.Cell;
import com.stowbase.content.docai.compare.SheetChange.ColumnChange;
import com.stowbase.content.docai.compare.SheetChange.RowChange;
import com.stowbase.content.docai.compare.TextChange.Segment;
import com.stowbase.content.docai.compare.TextChange.Type;
import com.stowbase.content.docai.compare.Workbook.Row;
import com.stowbase.content.docai.compare.Workbook.Sheet;
import java.text.Normalizer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.apache.poi.ss.util.CellReference;

/**
 * 스프레드시트 비교 — 시트는 이름으로, 열은 담긴 값으로, 행은 순서로 맞춘 뒤 칸을 견준다.
 * 행이나 열을 끼워 넣어 뒤가 밀린 것은 변경으로 보지 않는다. 칸 안의 띄어쓰기와 줄바꿈도 무시한다(본문 비교와 같다).
 */
@RequiredArgsConstructor
final class SheetComparer {

    /** 어느 행인지 알 수 있게 보여 주는 그대로인 칸 수 — 이름·번호는 대개 앞쪽 열에 있다 */
    private static final int LABEL_CELLS = 5;

    /** 그대로인 칸과 열의 첫 값에서 보여 주는 글자 수 */
    private static final int LABEL_CHARS = 80;

    /** 비어 있던 열에 이만큼 채우면 행마다 늘어놓지 않고 열을 더한 것으로 본다 */
    private static final int MIN_COLUMN_CELLS = 3;

    /** 열을 맞출 때 보는 앞쪽 행 수와 열 수 상한 — 넘는 열은 밀리지 않은 것으로 본다 */
    private static final int SAMPLE_ROWS = 500;

    private static final int MAX_COLUMNS = 200;

    /** 닮은 행을 찾느라 견주는 칸 수의 합계 상한 — 넘으면 남은 행은 차례로 짝짓는다(거칠어질 뿐 변경을 빠뜨리지 않는다) */
    private static final long MAX_WORK = 20_000_000;

    /** 돌려주는 칸 수 상한 — 화면이 한 번에 그린다 */
    static final int MAX_CELLS = 5_000;

    private final int maxChanges;
    private final int maxChars;

    /** @param more 상한에 걸려 뒤쪽 변경을 뺐는지 */
    record Result(List<SheetChange> sheets, boolean more) {}

    Result compare(Workbook before, Workbook after) {
        var room = new Room();
        var matched = new IdentityHashMap<Sheet, Sheet>();
        Set<Sheet> unmatched = Collections.newSetFromMap(new IdentityHashMap<>());
        unmatched.addAll(before.sheets());
        match(before.sheets(), after.sheets(), Sheet::name, unmatched, matched);
        match(before.sheets(), after.sheets(), Sheet::rows, unmatched, matched); // 이름만 바꾼 시트
        var changes = new ArrayList<SheetChange>();
        for (Sheet sheet : after.sheets()) {
            Sheet old = matched.get(sheet);
            var change = old == null
                    ? whole(sheet, Type.INSERTED, room)
                    : new Pair(old, sheet, columnsOf(old.rows(), sheet.rows()), room).compare();
            if (change != null) {
                changes.add(change);
            }
        }
        before.sheets().stream().filter(unmatched::contains).forEach(sheet -> {
            var change = whole(sheet, Type.DELETED, room);
            if (change != null) {
                changes.add(change);
            }
        });
        return new Result(List.copyOf(changes), room.more);
    }

    /** 아직 짝이 없는 시트 가운데 key 가 같은 것끼리 앞에서부터 짝짓는다. */
    private static <K> void match(
            List<Sheet> before,
            List<Sheet> after,
            Function<Sheet, K> key,
            Set<Sheet> unmatched,
            Map<Sheet, Sheet> matched) {
        var waiting = new HashMap<K, Deque<Sheet>>();
        before.stream()
                .filter(unmatched::contains)
                .forEach(sheet -> waiting.computeIfAbsent(key.apply(sheet), k -> new ArrayDeque<>())
                        .add(sheet));
        for (Sheet sheet : after) {
            var same = matched.containsKey(sheet) ? null : waiting.get(key.apply(sheet));
            if (same != null && !same.isEmpty()) {
                matched.put(sheet, same.remove());
                unmatched.remove(matched.get(sheet));
            }
        }
    }

    /** 새로 생기거나 없어진 시트 */
    private static SheetChange whole(Sheet sheet, Type type, Room room) {
        if (!room.next()) {
            return null;
        }
        var rows = new ArrayList<RowChange>();
        for (Row row : sheet.rows()) {
            if (!room.next()) {
                break;
            }
            rows.add(room.row(row, type));
        }
        return new SheetChange(sheet.name(), null, type, List.of(), rows);
    }

    /**
     * 열의 짝.
     *
     * @param toAfter  앞 버전의 열 → 뒤 버전의 열
     * @param deleted  지운 열(앞 버전)
     * @param inserted 끼워 넣은 열(뒤 버전)
     */
    private record Columns(Map<Integer, Integer> toAfter, Set<Integer> deleted, Set<Integer> inserted) {}

    private static Columns columnsOf(List<Row> before, List<Row> after) {
        if (before.isEmpty() || after.isEmpty()) {
            return new Columns(Map.of(), Set.of(), Set.of());
        }
        var beforeCells = countCells(before);
        var afterCells = countCells(after);
        if (beforeCells.size() <= MAX_COLUMNS && afterCells.size() <= MAX_COLUMNS) {
            var shifted = shifted(before, after, List.copyOf(beforeCells.keySet()), List.copyOf(afterCells.keySet()));
            if (shifted != null) {
                return shifted;
            }
        }
        var toAfter = new HashMap<Integer, Integer>();
        var deleted = onlyIn(beforeCells, afterCells);
        var inserted = onlyIn(afterCells, beforeCells);
        Stream.concat(beforeCells.keySet().stream(), afterCells.keySet().stream())
                .filter(column -> !deleted.contains(column) && !inserted.contains(column))
                .forEach(column -> toAfter.put(column, column));
        return new Columns(toAfter, deleted, inserted);
    }

    private static TreeMap<Integer, Integer> countCells(List<Row> rows) {
        var counts = new TreeMap<Integer, Integer>();
        rows.forEach(row -> row.cells().keySet().forEach(column -> counts.merge(column, 1, Integer::sum)));
        return counts;
    }

    private static Set<Integer> onlyIn(Map<Integer, Integer> cells, Map<Integer, Integer> other) {
        var only = new TreeSet<Integer>();
        cells.forEach((column, count) -> {
            if (count >= MIN_COLUMN_CELLS && !other.containsKey(column)) {
                only.add(column);
            }
        });
        return only;
    }

    /** @return 열이 밀렸다고 보는 편이 같은 값이 뚜렷이 많을 때만 그 짝, 아니면 null */
    private static Columns shifted(
            List<Row> before, List<Row> after, List<Integer> beforeColumns, List<Integer> afterColumns) {
        var beforeValues = values(before);
        var afterValues = values(after);
        int[][] common = new int[beforeColumns.size()][afterColumns.size()];
        for (int b = 0; b < common.length; b++) {
            for (int a = 0; a < common[b].length; a++) {
                common[b][a] = common(beforeValues.get(beforeColumns.get(b)), afterValues.get(afterColumns.get(a)));
            }
        }
        int[] pairs = Alignment.of(beforeColumns.size(), afterColumns.size(), (b, a) -> common[b][a]);
        // 자리가 달라지는 열만 놓고 본다 — 그대로인 열까지 세면 오른쪽 끝에 끼운 열을 놓친다
        long moved = 0;
        long unmoved = 0;
        long cells = 0;
        var toAfter = new HashMap<Integer, Integer>();
        var deleted = new TreeSet<Integer>();
        var inserted = new TreeSet<>(afterColumns);
        for (int b = 0; b < pairs.length; b++) {
            Integer from = beforeColumns.get(b);
            Integer to = pairs[b] < 0 ? null : afterColumns.get(pairs[b]);
            if (!from.equals(to)) {
                int same = afterColumns.indexOf(from);
                unmoved += same < 0 ? 0 : common[b][same];
            }
            if (to == null) {
                deleted.add(from);
                continue;
            }
            if (!from.equals(to)) {
                moved += common[b][pairs[b]];
                cells += common(beforeValues.get(from), beforeValues.get(from));
            }
            toAfter.put(from, to);
            inserted.remove(to);
        }
        // 우연히 같은 값 몇 개로 밀렸다고 하지 않게, 밀린 칸의 절반은 값이 같아야 한다
        return moved * 4 > unmoved * 5 && moved * 2 >= cells ? new Columns(toAfter, deleted, inserted) : null;
    }

    /** 열 → 값마다 나온 횟수 */
    private static Map<Integer, Map<String, Integer>> values(List<Row> rows) {
        var values = new HashMap<Integer, Map<String, Integer>>();
        rows.stream()
                .limit(SAMPLE_ROWS)
                .forEach(row -> row.cells()
                        .forEach((column, value) -> values.computeIfAbsent(column, c -> new HashMap<>())
                                .merge(key(value), 1, Integer::sum)));
        return values;
    }

    private static int common(Map<String, Integer> one, Map<String, Integer> other) {
        if (one == null || other == null) {
            return 0;
        }
        if (one.size() > other.size()) {
            return common(other, one);
        }
        int common = 0;
        for (var entry : one.entrySet()) {
            common += Math.min(entry.getValue(), other.getOrDefault(entry.getKey(), 0));
        }
        return common;
    }

    private static String key(String value) {
        return TextComparer.key(Normalizer.normalize(value, Normalizer.Form.NFC))
                .replace("\t", "");
    }

    /** 양쪽에 다 있는 시트의 비교 */
    @RequiredArgsConstructor
    private static final class Pair {

        /** 뒤 버전의 열 → 견줄 값. 끼워 넣거나 지운 열은 없다 */
        private record Line(Row row, Map<Integer, String> keys) {

            /** XML 과 xls 의 글자에는 NUL 이 없다 */
            String key() {
                var key = new StringBuilder();
                keys.forEach((column, value) ->
                        key.append(column).append('\0').append(value).append('\0'));
                return key.toString();
            }

            int common(Line other) {
                int common = 0;
                for (var cell : keys.entrySet()) {
                    if (cell.getValue().equals(other.keys.get(cell.getKey()))) {
                        common++;
                    }
                }
                return common;
            }
        }

        private final Sheet before;
        private final Sheet after;
        private final Columns columns;
        private final Room room;
        private final List<RowChange> rows = new ArrayList<>();

        SheetChange compare() {
            boolean renamed = !before.name().equals(after.name());
            if (renamed && !room.next()) {
                return null;
            }
            var columnChanges = Stream.concat(
                            columns.deleted().stream().map(c -> columnChange(before, c, Type.DELETED)),
                            columns.inserted().stream().map(c -> columnChange(after, c, Type.INSERTED)))
                    .takeWhile(change -> room.next())
                    .peek(change -> room.use(change.header()))
                    .toList();
            compareRows(
                    lines(before, columns.toAfter(), columns.deleted()), lines(after, Map.of(), columns.inserted()));
            if (!renamed && columnChanges.isEmpty() && rows.isEmpty()) {
                return null;
            }
            return new SheetChange(
                    after.name(), renamed ? before.name() : null, Type.EQUAL, columnChanges, List.copyOf(rows));
        }

        private static ColumnChange columnChange(Sheet sheet, int column, Type type) {
            var values = sheet.rows().stream()
                    .map(row -> row.cells().get(column))
                    .filter(value -> value != null)
                    .toList();
            return new ColumnChange(
                    type, name(column), TextComparer.cut(values.getFirst(), LABEL_CHARS), values.size());
        }

        /** 견줄 칸이 없는 행(끼워 넣은 열에만 값이 있는 행)은 뺀다 */
        private static List<Line> lines(Sheet sheet, Map<Integer, Integer> toAfter, Set<Integer> skipped) {
            var lines = new ArrayList<Line>();
            for (Row row : sheet.rows()) {
                var keys = new TreeMap<Integer, String>();
                row.cells().forEach((column, value) -> {
                    if (!skipped.contains(column)) {
                        keys.put(toAfter.getOrDefault(column, column), SheetComparer.key(value));
                    }
                });
                if (!keys.isEmpty()) {
                    lines.add(new Line(row, keys));
                }
            }
            return lines;
        }

        private void compareRows(List<Line> old, List<Line> now) {
            int b = 0;
            int a = 0;
            for (var match : SequenceDiff.matches(
                    old.stream().map(Line::key).toList(),
                    now.stream().map(Line::key).toList())) {
                replace(old.subList(b, match.beforeStart()), now.subList(a, match.afterStart()));
                b = match.beforeStart() + match.length();
                a = match.afterStart() + match.length();
            }
            replace(old.subList(b, old.size()), now.subList(a, now.size()));
        }

        /** 다른 행 묶음 — 같은 칸이 많은 행끼리 짝지어 고친 행으로, 남는 것은 지우거나 끼워 넣은 행으로 */
        private void replace(List<Line> old, List<Line> now) {
            if (old.isEmpty() && now.isEmpty() || room.more) {
                return;
            }
            int width = old.stream().mapToInt(line -> line.keys().size()).max().orElse(0);
            int[] pairs = Alignment.fits(old.size(), now.size()) && room.work((long) old.size() * now.size() * width)
                    ? Alignment.of(old.size(), now.size(), (b, a) -> old.get(b).common(now.get(a)))
                    : Alignment.inOrder(old.size(), now.size());
            int a = 0;
            for (int b = 0; b < pairs.length; b++) {
                if (pairs[b] < 0) {
                    whole(old.get(b), Type.DELETED);
                    continue;
                }
                while (a < pairs[b]) {
                    whole(now.get(a++), Type.INSERTED);
                }
                edited(old.get(b), now.get(a++));
            }
            while (a < now.size()) {
                whole(now.get(a++), Type.INSERTED);
            }
        }

        private void whole(Line line, Type type) {
            if (room.next()) {
                rows.add(room.row(line.row(), type));
            }
        }

        private void edited(Line old, Line now) {
            if (!room.next()) {
                return;
            }
            var toBefore = new HashMap<Integer, Integer>();
            columns.toAfter().forEach((from, to) -> toBefore.put(to, from));
            var targets = new TreeSet<>(old.keys().keySet());
            targets.addAll(now.keys().keySet());
            var cells = new ArrayList<Cell>();
            int labels = 0;
            for (int column : targets) {
                String from = old.row().cells().get(toBefore.getOrDefault(column, column));
                String to = now.row().cells().get(column);
                boolean same = Objects.equals(old.keys().get(column), now.keys().get(column));
                if (same && labels++ >= LABEL_CELLS) {
                    continue;
                }
                var segments = same
                        ? List.of(new Segment(Type.EQUAL, TextComparer.cut(to, LABEL_CHARS)))
                        : room.segments(from, to);
                var fitted = room.fit(segments);
                if (!fitted.isEmpty()) {
                    cells.add(new Cell(name(column), fitted));
                }
            }
            rows.add(new RowChange(old.row().number(), now.row().number(), cells));
        }
    }

    private static String name(int column) {
        return CellReference.convertNumToColString(column);
    }

    /** 돌려줄 수 있는 남은 양 */
    private final class Room {

        private int changes;
        private int chars;
        private boolean more;
        private long work;
        private int cells;

        /** @return 하나 더 담을 수 없으면 false */
        boolean next() {
            if (more || changes >= maxChanges || chars >= maxChars) {
                more = true;
                return false;
            }
            changes++;
            return true;
        }

        boolean work(long cells) {
            if (work + cells > MAX_WORK) {
                return false;
            }
            work += cells;
            return true;
        }

        void use(String text) {
            chars += text.length();
        }

        RowChange row(Row row, Type type) {
            var cells = row.cells().entrySet().stream()
                    .map(cell -> new Cell(name(cell.getKey()), fit(List.of(new Segment(type, cell.getValue())))))
                    .filter(cell -> !cell.segments().isEmpty())
                    .toList();
            return type == Type.INSERTED
                    ? new RowChange(null, row.number(), cells)
                    : new RowChange(row.number(), null, cells);
        }

        List<Segment> fit(List<Segment> segments) {
            if (++cells > MAX_CELLS) {
                more = true;
                return List.of();
            }
            var fitted = new ArrayList<Segment>();
            for (Segment segment : segments) {
                String text = TextComparer.cut(segment.text(), Math.max(0, maxChars - chars));
                more |= text.length() < segment.text().length();
                if (!text.isEmpty()) {
                    fitted.add(new Segment(segment.type(), text));
                    use(text);
                }
            }
            return fitted;
        }

        /** 바뀐 칸 — 긴 글이면 바뀐 낱말과 그 앞뒤만 */
        List<Segment> segments(String from, String to) {
            if (from == null) {
                return List.of(new Segment(Type.INSERTED, to));
            }
            if (to == null) {
                return List.of(new Segment(Type.DELETED, from));
            }
            int left = Math.max(0, maxChars - chars) + 2; // 양쪽 끝에 붙는 줄바꿈은 아래에서 뺀다
            var result = new TextComparer(maxChanges, left).compare(from, to);
            more |= result.more();
            boolean oneLine = from.indexOf('\n') < 0 && to.indexOf('\n') < 0;
            var segments = new ArrayList<Segment>();
            for (TextChange change : result.changes()) {
                if (!segments.isEmpty()) {
                    segments.add(new Segment(Type.EQUAL, " … "));
                }
                for (Segment segment : change.segments()) { // 줄 끝 표시는 칸이 한 줄이면 뺀다
                    segments.add(
                            oneLine ? new Segment(segment.type(), segment.text().replace("\n", "")) : segment);
                }
            }
            return segments;
        }
    }
}
