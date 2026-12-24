package com.stowbase.content.docai.compare;

import com.stowbase.content.docai.compare.SequenceDiff.Match;
import com.stowbase.content.docai.compare.TextChange.Segment;
import com.stowbase.content.docai.compare.TextChange.Type;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 본문 비교 — 줄로 먼저 맞추고, 다른 줄 묶음 안에서 낱말로 맞춘다. 띄어쓰기와 줄바꿈만 다른 곳은 같은 것으로 본다
 * (PDF 는 쪽 폭에 맞춰 줄이 낱말 가운데서도 바뀐다). 탭은 추출기가 표의 칸 사이에 넣는 글자라 무시하지 않는다 — 값이 옆 칸으로 옮겨간 것도 변경이다.
 */
public final class TextComparer {

    /** 바뀐 곳 앞뒤로 보여 주는 같은 글의 글자 수 */
    static final int CONTEXT = 80;

    private static final Pattern SPACES = Pattern.compile("[\\s\\p{Z}\\u200B\\uFEFF&&[^\\t]]+");

    private static final Pattern CELLS = Pattern.compile("(?<=\t)|(?=\t)");

    private final int maxChanges;
    private final int maxChars;

    /**
     * @param maxChanges 돌려주는 바뀐 곳 수 상한
     * @param maxChars   돌려주는 글자 수 상한
     */
    public TextComparer(int maxChanges, int maxChars) {
        this.maxChanges = maxChanges;
        this.maxChars = maxChars;
    }

    /** @param more 상한에 걸려 뒤쪽 변경을 뺐는지 */
    public record Result(List<TextChange> changes, boolean more) {}

    public Result compare(String before, String after) {
        List<String> beforeLines = lines(before);
        List<String> afterLines = lines(after);
        var changes = new Changes();
        int b = 0;
        int a = 0;
        for (Match match : SequenceDiff.matches(keys(beforeLines), keys(afterLines))) {
            compareWords(
                    beforeLines.subList(b, match.beforeStart()), afterLines.subList(a, match.afterStart()), changes);
            a = match.afterStart() + match.length();
            b = match.beforeStart() + match.length();
            for (String line : afterLines.subList(match.afterStart(), a)) {
                changes.equal(line + "\n");
            }
        }
        compareWords(beforeLines.subList(b, beforeLines.size()), afterLines.subList(a, afterLines.size()), changes);
        return changes.finish();
    }

    private static void compareWords(List<String> beforeLines, List<String> afterLines, Changes changes) {
        List<String> before = words(beforeLines);
        List<String> after = words(afterLines);
        int b = 0;
        int a = 0;
        for (Match match : SequenceDiff.matches(keys(before), keys(after))) {
            changes.replace(before.subList(b, match.beforeStart()), after.subList(a, match.afterStart()));
            a = match.afterStart() + match.length();
            b = match.beforeStart() + match.length();
            changes.equal(String.join("", after.subList(match.afterStart(), a)));
        }
        changes.replace(before.subList(b, before.size()), after.subList(a, after.size()));
    }

    /** 빈 줄은 뺀다. 한글을 자모로 풀어 적은 문서(macOS)도 같은 글자로 본다 */
    private static List<String> lines(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFC)
                .lines()
                .map(String::stripTrailing)
                .filter(line -> !line.isEmpty())
                .toList();
    }

    /** 낱말마다 뒤따르는 띄어쓰기나 줄바꿈을 붙여 둔다 */
    private static List<String> words(List<String> lines) {
        var words = new ArrayList<String>();
        for (String line : lines) {
            int start = words.size();
            for (String cell : CELLS.split(line)) {
                if (cell.equals("\t")) {
                    words.add(cell);
                    continue;
                }
                for (String word : SPACES.split(cell)) {
                    if (!word.isEmpty()) {
                        words.add(word + " ");
                    }
                }
            }
            if (words.size() > start) {
                words.add(words.removeLast().stripTrailing() + "\n");
            }
        }
        return words;
    }

    private static List<String> keys(List<String> texts) {
        return texts.stream().map(TextComparer::key).toList();
    }

    private static String key(String text) {
        return SPACES.matcher(text).replaceAll("");
    }

    /** 조각을 이어 받아 바뀐 곳마다 묶는다. 두 변경 사이의 같은 글이 짧으면 한 묶음으로 둔다 */
    private final class Changes {

        private final List<TextChange> done = new ArrayList<>();
        private final StringBuilder equal = new StringBuilder();
        private List<Segment> current = new ArrayList<>();
        private int chars;
        private boolean more;

        void equal(String text) {
            if (more) {
                return;
            }
            equal.append(text);
            if (current.isEmpty()) {
                int extra = equal.length() - 2 * CONTEXT;
                if (extra > CONTEXT) { // 앞 문맥으로 쓸 만큼만 남긴다
                    equal.delete(0, extra);
                }
            } else if (equal.length() > 2 * CONTEXT) {
                closeCurrent();
            }
        }

        void replace(List<String> before, List<String> after) {
            String deleted = String.join("", before);
            String inserted = String.join("", after);
            if (more || key(deleted).equals(key(inserted))) {
                equal(inserted);
                return;
            }
            if (current.isEmpty()) {
                if (done.size() >= maxChanges || chars >= maxChars) {
                    more = true;
                    return;
                }
                add(Type.EQUAL, tail(equal));
            } else {
                add(Type.EQUAL, equal.toString());
            }
            equal.setLength(0);
            // 다 담지 못하면 나눠 담는다 — 한쪽만 보이면 바꾼 것이 지운 것으로 읽힌다
            int room = Math.max(0, maxChars - chars);
            more = deleted.length() + inserted.length() > room;
            int deletedRoom = Math.max(room / 2, room - inserted.length());
            add(Type.DELETED, cut(deleted, deletedRoom));
            add(Type.INSERTED, inserted);
        }

        Result finish() {
            if (!current.isEmpty()) {
                closeCurrent();
            }
            return new Result(List.copyOf(done), more);
        }

        private void closeCurrent() {
            add(Type.EQUAL, cut(equal.toString(), CONTEXT));
            done.add(new TextChange(current));
            current = new ArrayList<>();
        }

        private void add(Type type, String text) {
            text = cut(text, Math.max(0, maxChars - chars));
            if (!text.isEmpty()) {
                current.add(new Segment(type, text));
                chars += text.length();
            }
        }

        private static String tail(CharSequence text) {
            int start = Math.max(0, text.length() - CONTEXT);
            if (start > 0 && Character.isLowSurrogate(text.charAt(start))) {
                start++;
            }
            return text.subSequence(start, text.length()).toString();
        }

        /** 두 자리로 적는 글자(이모지 등)를 반으로 자르지 않는다 */
        private static String cut(String text, int max) {
            if (text.length() <= max) {
                return text;
            }
            return text.substring(0, max > 0 && Character.isHighSurrogate(text.charAt(max - 1)) ? max - 1 : max);
        }
    }
}
