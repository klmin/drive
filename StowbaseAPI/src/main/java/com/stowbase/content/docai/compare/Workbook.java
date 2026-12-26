package com.stowbase.content.docai.compare;

import java.util.List;
import java.util.SortedMap;

/**
 * 비교할 스프레드시트 — 빈 칸과 빈 행은 없다.
 *
 * @param truncated 글자 수 상한에 걸려 거기까지만 읽었는지
 */
record Workbook(List<Sheet> sheets, boolean truncated) {

    record Sheet(String name, List<Row> rows) {}

    /**
     * @param number 화면에 보이는 행 번호(1부터)
     * @param cells  열(0부터) → 화면에 보이는 값
     */
    record Row(int number, SortedMap<Integer, String> cells) {}
}
