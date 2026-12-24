package com.stowbase.content.docai.compare;

import com.stowbase.content.docai.extract.ExtractedText;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * PDF 의 쪽마다 되풀이되는 줄(머리글·바닥글)을 본문에서 걷어 맨 앞에 한 번만 두고 쪽 번호는 지운다 —
 * 그대로 두면 문단 하나만 늘어도 쪽이 밀려 쪽 경계마다 바뀐 것으로 보인다.
 * <p>
 * 진짜 변경을 숨기지 않게 좁게 본다. 표지와 마지막 쪽 말고 한 쪽이라도 빠지면 본문으로 두고,
 * 두 버전에서 나오는 쪽이 다르면(한 버전에서만 표지에 있는 등) 걷지 않는다.
 */
final class RunningLines {

    /** 쪽의 위·아래에서 살펴보는 줄 수 */
    private static final int EDGE = 5;

    private static final String PAGE = "\0";
    private static final Pattern NUMBER = Pattern.compile("(?<!\\d)\\d{1,6}(?!\\d)");
    private static final Pattern TOTAL = Pattern.compile("\\s?(?:/|of)\\s?(\\d{1,6})(?!\\d)");
    private static final Pattern SPACES = Pattern.compile("[\\s\\p{Z}]+");

    record Pair(String before, String after) {}

    /** 되풀이되는지 견주는 줄. text 의 쪽 번호 자리는 {@link #PAGE}, offset 은 쪽 번호와 실제 쪽의 차이(쪽 번호가 없으면 null) */
    private record Key(boolean top, String text, Integer offset) {}

    /** 나오는 쪽 — step 이 2 면 홀수 쪽이나 짝수 쪽에만 있다 */
    private record Coverage(int start, int step, boolean missingLast) {}

    private final ExtractedText source;
    private final List<List<String>> pages = new ArrayList<>();
    /** 가장자리 줄마다 나오는 쪽 → 그 쪽에서의 줄 번호 */
    private final Map<Key, TreeMap<Integer, Integer>> edges = new HashMap<>();

    private RunningLines(ExtractedText source) {
        this.source = source;
        List<Integer> starts = source.pageStarts();
        for (int i = 0; i < starts.size(); i++) {
            int end = i + 1 < starts.size() ? starts.get(i + 1) : source.text().length();
            pages.add(source.text()
                    .substring(starts.get(i), end)
                    .lines()
                    .filter(line -> !line.isBlank())
                    .toList());
        }
        for (int page = 0; page < pages.size(); page++) {
            int size = pages.get(page).size();
            for (int i = 0; i < Math.min(EDGE, size); i++) {
                collect(true, page, i);
                collect(false, page, size - 1 - i);
            }
        }
    }

    static Pair hoist(ExtractedText before, ExtractedText after) {
        var b = new RunningLines(before);
        var a = new RunningLines(after);
        return new Pair(b.hoistAgainst(a), a.hoistAgainst(b));
    }

    private void collect(boolean top, int page, int index) {
        String text = SPACES.matcher(pages.get(page).get(index)).replaceAll(" ").strip();
        List<Key> keys = new ArrayList<>(List.of(new Key(top, text, null)));
        Matcher number = NUMBER.matcher(text);
        while (number.find()) {
            int value = Integer.parseInt(number.group());
            // 쪽 번호는 실제 쪽보다 클 수 없다고 본다 — 연도나 금액이 쪽마다 1씩 커지는 것과 가린다
            if (value >= 1 && value <= page + 1) {
                String rest = text.substring(number.end());
                Matcher total = TOTAL.matcher(rest);
                if (total.lookingAt() && Integer.parseInt(total.group(1)) == pages.size()) {
                    rest = rest.substring(total.end());
                }
                keys.add(new Key(top, text.substring(0, number.start()) + PAGE + rest, value - page));
            }
        }
        // 한 쪽에 같은 줄이 여럿이면 가장자리에 가까운 것
        keys.forEach(key -> edges.computeIfAbsent(key, k -> new TreeMap<>()).putIfAbsent(page, index));
    }

    /** @return 되풀이되는 줄이 아니면 null */
    private Coverage coverage(TreeMap<Integer, Integer> found) {
        if (found.size() < 2) {
            return null;
        }
        int start = found.firstKey();
        int step = found.higherKey(start) - start;
        int last = found.lastKey();
        if (step > (pages.size() < 4 ? 1 : 2)
                || start > step
                || last + 2 * step < pages.size()
                || last - start != (found.size() - 1) * step
                || found.keySet().stream().anyMatch(page -> (page - start) % step != 0)) {
            return null;
        }
        return new Coverage(start, step, last + step < pages.size());
    }

    /** 다른 버전에도 있는 줄인데 나오는 쪽이 다르면 그 자체가 변경이라 걷지 않는다. 쪽 번호뿐인 줄은 상관없다 */
    private boolean sameIn(RunningLines other, Key key, Coverage coverage) {
        if (key.text().equals(PAGE)) {
            return true;
        }
        List<Coverage> others = other.edges.entrySet().stream()
                .filter(edge ->
                        edge.getKey().top() == key.top() && edge.getKey().text().equals(key.text()))
                .map(edge -> other.coverage(edge.getValue()))
                .toList();
        return others.isEmpty() || others.contains(coverage);
    }

    private String hoistAgainst(RunningLines other) {
        if (pages.isEmpty()) {
            return source.text();
        }
        List<Map<Integer, String>> running = new ArrayList<>();
        pages.forEach(page -> running.add(new HashMap<>()));
        edges.forEach((key, found) -> {
            Coverage coverage = coverage(found);
            if (coverage != null && sameIn(other, key, coverage)) {
                found.forEach((page, index) -> running.get(page).put(index, key.text()));
            }
        });
        var head = new LinkedHashSet<String>();
        var body =
                new StringBuilder(source.text().substring(0, source.pageStarts().getFirst()));
        for (int page = 0; page < pages.size(); page++) {
            for (int i = 0; i < pages.get(page).size(); i++) {
                String text = running.get(page).get(i);
                if (text == null) {
                    body.append(pages.get(page).get(i)).append('\n');
                } else if (!text.contains(PAGE) || text.codePoints().anyMatch(Character::isLetterOrDigit)) {
                    head.add(text.replace(PAGE, ""));
                }
            }
        }
        return head.isEmpty() ? body.toString() : String.join("\n", head) + "\n" + body;
    }
}
