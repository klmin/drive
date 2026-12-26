package com.stowbase.content.docai.compare;

import com.stowbase.content.docai.compare.TextChange.Segment;
import com.stowbase.content.docai.compare.TextChange.Type;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * 시트 하나에서 바뀐 곳.
 *
 * @param previousName 시트 이름만 바꿨으면 앞 버전의 이름, 아니면 null
 * @param type         새 시트면 INSERTED, 없어진 시트면 DELETED, 양쪽에 있으면 EQUAL
 * @param columns      통째로 끼워 넣거나 지운 열
 */
public record SheetChange(
        String name, String previousName, Type type, List<ColumnChange> columns, List<RowChange> rows) {

    /**
     * @param column 열 이름(A, B, …). 지운 열은 앞 버전의 이름
     * @param header 그 열의 첫 값
     * @param cells  값이 있는 칸 수
     */
    public record ColumnChange(Type type, String column, String header, int cells) {}

    /**
     * @param beforeRow 앞 버전의 행 번호. 끼워 넣은 행이면 null
     * @param afterRow  뒤 버전의 행 번호. 지운 행이면 null
     * @param cells     바뀐 칸과, 어느 행인지 알 수 있게 붙인 앞쪽의 그대로인 칸
     */
    public record RowChange(Integer beforeRow, Integer afterRow, List<Cell> cells) {}

    public record Cell(String column, List<Segment> segments) {}

    /** AI 요약에 보낼 글 — 칸마다 주소를 붙인다 */
    List<TextChange> toText() {
        var sheet = switch (type) {
            case EQUAL ->
                previousName == null
                        ? Stream.<TextChange>empty()
                        : Stream.of(text(
                                "sheet name: ",
                                new Segment(Type.DELETED, previousName),
                                new Segment(Type.INSERTED, name)));
            default -> Stream.of(text("sheet: ", new Segment(type, name)));
        };
        var changes = Stream.concat(
                columns.stream()
                        .map(c -> text(
                                "%s!%s (column, %d cells): ".formatted(name, c.column(), c.cells()),
                                new Segment(c.type(), c.header()))),
                rows.stream().map(this::text));
        return Stream.concat(sheet, changes).toList();
    }

    private static TextChange text(String label, Segment... segments) {
        return new TextChange(Stream.concat(Stream.of(new Segment(Type.EQUAL, label)), Stream.of(segments))
                .toList());
    }

    private TextChange text(RowChange row) {
        int number = row.afterRow() == null ? row.beforeRow() : row.afterRow();
        var segments = new ArrayList<Segment>();
        for (Cell cell : row.cells()) {
            segments.add(new Segment(Type.EQUAL, "%s!%s%d: ".formatted(name, cell.column(), number)));
            segments.addAll(cell.segments());
            segments.add(new Segment(Type.EQUAL, "\n"));
        }
        return new TextChange(segments);
    }
}
