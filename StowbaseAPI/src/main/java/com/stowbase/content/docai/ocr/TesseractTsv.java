package com.stowbase.content.docai.ocr;

import java.util.Arrays;

/**
 * tesseract 결과 → 본문. 확신도가 낮은 낱말을 버린다 — 사진의 무늬가 글자로 읽혀 검색을 어지럽히지 않게.
 * 확신도는 TSV 에만, 띄어쓰기는 txt 에만 있어 둘을 맞춰 본다. TSV 는 한글을 음절마다 다른 낱말로 나눈다("계 약 을").
 */
final class TesseractTsv {

    private static final int COLUMNS = 12;
    private static final int LEVEL = 0;
    private static final int BLOCK = 2;
    private static final int LINE = 4;
    private static final int CONFIDENCE = 10;
    private static final int TEXT = 11;
    private static final String WORD = "5";

    private TesseractTsv() {}

    /** @param plain 같은 쪽의 txt 출력. 낱말의 순서가 TSV 와 같다 */
    static String toText(String tsv, String plain, int minConfidence) {
        var text = new StringBuilder();
        String line = null;
        int position = 0; // plain 에서 다음 낱말을 찾을 곳
        boolean spaced = false; // 앞에 남긴 낱말과 떨어져 있는지
        for (String row : (Iterable<String>) tsv.lines()::iterator) {
            String[] columns = row.split("\t", COLUMNS);
            if (columns.length < COLUMNS || !WORD.equals(columns[LEVEL]) || columns[TEXT].isBlank()) {
                continue;
            }
            String word = columns[TEXT].strip();
            int start = skipWhitespace(plain, position);
            boolean found = plain.startsWith(word, start);
            spaced |= start > position || !found;
            if (found) {
                position = start + word.length();
            }
            if (Double.parseDouble(columns[CONFIDENCE]) < minConfidence) {
                spaced = true; // 버린 자리의 앞뒤가 한 낱말로 붙지 않게
                continue;
            }
            String current = String.join(":", Arrays.copyOfRange(columns, BLOCK, LINE + 1));
            if (line != null && !current.equals(line)) {
                text.append('\n');
            } else if (line != null && spaced) {
                text.append(' ');
            }
            text.append(word);
            line = current;
            spaced = !found;
        }
        return text.toString();
    }

    private static int skipWhitespace(String text, int from) {
        int at = from;
        while (at < text.length() && Character.isWhitespace(text.charAt(at))) {
            at++;
        }
        return at;
    }
}
