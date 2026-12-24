package com.stowbase.content.docai.compare;

import com.stowbase.content.docai.extract.ExtractedText;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

/**
 * PDF 의 쪽마다 되풀이되는 줄(머리글·바닥글)을 본문에서 걷어 맨 앞에 한 번만 두고 쪽 번호는 지운다 —
 * 그대로 두면 문단 하나만 늘어도 쪽이 밀려 쪽 경계마다 바뀐 것으로 보인다.
 * <p>
 * 진짜 변경을 숨기지 않게 좁게 본다. 쪽 가장자리에서 빈틈없이 이어지고 모든 쪽(표지와 마지막 쪽은 없어도 된다)에서 같은 자리에 있으며,
 * 두 버전에서 똑같이 되풀이되는 줄만 걷는다. 애매하면 본문으로 둔다 — 쪽 번호가 섞여 보이는 편이 변경을 놓치는 것보다 낫다.
 * <p>
 * 글만으로는 가릴 수 없어 놓치는 것: 숫자만 있는 줄의 숫자, 전체 쪽수와 같은 "N/전체"의 전체,
 * 쪽마다 하나씩 있던 줄이 쪽 수와 함께 늘거나 준 것, 그런 줄을 사이에 두고 본문이 옆 쪽으로 옮겨진 것.
 */
final class RunningLines {

    /** 쪽의 위·아래에서 살펴보는 줄 수 */
    private static final int EDGE = 5;

    /** 넘으면 되풀이되는 줄로 보지 않는다 — 줄·쪽마다 후보를 만들므로 메모리를 묶는다 */
    private static final int MAX_LENGTH = 200;

    private static final int MAX_NUMBERS = 8;
    private static final int MAX_PAGES = 5_000;

    private static final String PAGE = "\0";
    private static final String PAGE_COUNT = "\1";
    private static final Pattern NUMBER = Pattern.compile("(?<!\\d)\\d{1,6}(?!\\d)");
    private static final Pattern TOTAL = Pattern.compile("\\s?(?:/|of)\\s?(\\d{1,6})(?!\\d|\\s?[/.-]\\s?\\d)");
    private static final Pattern SPACES = Pattern.compile("[\\s\\p{Z}]+");
    /** 쪽 번호와 그 장식뿐인 줄("- 1 -") */
    private static final Pattern ONLY_PAGE = Pattern.compile("[-–—|/().\\[\\] ]*\0\1?[-–—|/().\\[\\] ]*");
    /** 쪽 번호라고 밝힌 줄. 이런 표시가 없는 숫자는 조항·부록 번호일 수 있어 본문으로 둔다 */
    private static final Pattern LABELED = Pattern.compile(
            "\0\1|(?<!\\p{L})(?:page|pg\\.?|p\\.|페이지|쪽) ?\0|\0 ?(?:페이지|쪽)(?!\\p{L})", Pattern.CASE_INSENSITIVE);

    record Pair(String before, String after) {}

    /**
     * 되풀이되는지 견주는 줄.
     *
     * @param distance 가장자리에서 몇 번째 줄인지(0부터)
     * @param text     쪽 번호 자리는 {@link #PAGE}, 바로 뒤의 전체 쪽수 자리는 {@link #PAGE_COUNT}
     * @param offset   쪽 번호와 실제 쪽의 차이. 쪽 번호가 없으면 null
     */
    private record Key(boolean top, int distance, String text, Integer offset) {}

    /** 나오는 쪽 — step 이 2 면 홀수 쪽이나 짝수 쪽에만 있다 */
    private record Coverage(int start, int step, boolean missingLast) {}

    private final ExtractedText source;
    private final List<List<String>> pages = new ArrayList<>();
    /** 되풀이되는 줄 → 나오는 쪽마다 그 쪽에서의 줄 번호 */
    private final Map<Key, TreeMap<Integer, Integer>> running = new HashMap<>();
    /** 문서에 있는 모든 줄과, 가장자리 줄에서 쪽 번호를 뺀 글 */
    private final Set<String> texts = new HashSet<>();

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
                collect(true, i, page, i);
                collect(false, i, page, size - 1 - i);
            }
        }
        running.keySet().forEach(key -> texts.add(key.text()));
        pages.forEach(lines -> lines.forEach(line -> texts.add(normalize(line))));
        dropBroken();
        settleShared();
        dropBroken();
    }

    static Pair hoist(ExtractedText before, ExtractedText after) {
        if (!supports(before) || !supports(after)) {
            return new Pair(before.text(), after.text());
        }
        var b = new RunningLines(before);
        var a = new RunningLines(after);
        Set<Key> fromBefore = b.hoistable(a);
        Set<Key> fromAfter = a.hoistable(b);
        // 같은 쪽이 되풀이되는 문서에서 쪽을 지운 것은 걷고 나면 보이지 않는다
        if (b.wholePages(fromBefore) != a.wholePages(fromAfter)) {
            return new Pair(before.text(), after.text());
        }
        return new Pair(b.textWithout(fromBefore, a), a.textWithout(fromAfter, b));
    }

    private static boolean supports(ExtractedText text) {
        return !text.pageStarts().isEmpty() && text.pageStarts().size() <= MAX_PAGES;
    }

    private static String normalize(String line) {
        return SPACES.matcher(line).replaceAll(" ").strip();
    }

    private void collect(boolean top, int distance, int page, int index) {
        String line = pages.get(page).get(index);
        if (line.length() > MAX_LENGTH) {
            return;
        }
        String text = normalize(line);
        add(new Key(top, distance, text, null), page, index);
        List<MatchResult> numbers = NUMBER.matcher(text).results().toList();
        if (numbers.size() > MAX_NUMBERS) {
            return;
        }
        for (MatchResult number : numbers) {
            int value = Integer.parseInt(number.group());
            // 쪽 번호는 실제 쪽보다 클 수 없다고 본다 — 연도나 금액이 쪽마다 1씩 커지는 것과 가린다
            if (value >= 1 && value <= page + 1) {
                String rest = text.substring(number.end());
                Matcher total = TOTAL.matcher(rest);
                if (total.lookingAt() && Integer.parseInt(total.group(1)) == pages.size()) {
                    rest = PAGE_COUNT + rest.substring(total.end());
                }
                String numbered = text.substring(0, number.start()) + PAGE + rest;
                if (onlyPage(numbered) || LABELED.matcher(numbered).find()) {
                    add(new Key(top, distance, numbered, value - page), page, index);
                }
            }
        }
    }

    private static boolean onlyPage(String text) {
        return ONLY_PAGE.matcher(text).matches();
    }

    private void add(Key key, int page, int index) {
        running.computeIfAbsent(key, k -> new TreeMap<>()).put(page, index);
    }

    private void dropBroken() {
        running.values().removeIf(found -> coverage(found) == null);
    }

    /**
     * 짧은 쪽에서는 한 줄이 위에서도 아래에서도 세어진다. 가까운 가장자리의 것으로만 둔다 —
     * 둘 다로 세면 한쪽 줄을 지워도 남은 줄이 대신해 지운 것이 드러나지 않는다.
     */
    private void settleShared() {
        List<Map<Integer, Key>> owners = owners(running.keySet());
        running.forEach((key, found) -> found.entrySet()
                .removeIf(
                        line -> !owners.get(line.getKey()).get(line.getValue()).equals(key)));
    }

    /** @return 쪽마다 줄 번호 → 그 줄을 걷는 Key */
    private List<Map<Integer, Key>> owners(Set<Key> keys) {
        List<Map<Integer, Key>> owners = new ArrayList<>();
        pages.forEach(page -> owners.add(new HashMap<>()));
        for (Key key : keys) {
            running.get(key).forEach((page, index) -> {
                boolean upper = index < pages.get(page).size() - 1 - index;
                owners.get(page).merge(index, key, (one, two) -> one.top() == upper ? one : two);
            });
        }
        return owners;
    }

    /** @return 되풀이되는 줄이 아니면 null */
    private Coverage coverage(TreeMap<Integer, Integer> found) {
        if (found == null || found.size() < 2) {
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

    /**
     * 다른 버전에서도 같은 쪽·같은 번호로 되풀이되거나, 다른 버전에는 아예 없는 글(머리글을 고친 것)일 때만 걷는다.
     * 나오는 자리가 달라진 것은 그 자체가 변경이다. 쪽 번호뿐인 줄은 상관없다.
     */
    private Set<Key> hoistable(RunningLines other) {
        var keys = new HashSet<Key>();
        running.forEach((key, found) -> {
            if (onlyPage(key.text())
                    || coverage(found).equals(other.coverage(other.running.get(key)))
                    || other.lacks(key, linesOf(found))) {
                keys.add(key);
            }
        });
        // 가장자리와의 사이에 본문이 끼면 되풀이되는 줄이 아니다
        while (keys.removeIf(key -> key.distance() > 0 && !followsEdge(key, keys))) {}
        return keys;
    }

    private List<String> linesOf(Map<Integer, Integer> found) {
        return found.entrySet().stream()
                .map(line -> normalize(pages.get(line.getKey()).get(line.getValue())))
                .toList();
    }

    private boolean lacks(Key key, List<String> lines) {
        return !texts.contains(key.text()) && lines.stream().noneMatch(texts::contains);
    }

    private boolean followsEdge(Key key, Set<Key> keys) {
        var outer = new HashSet<Integer>();
        for (Key candidate : keys) {
            if (candidate.top() == key.top() && candidate.distance() == key.distance() - 1) {
                outer.addAll(running.get(candidate).keySet());
            }
        }
        return outer.containsAll(running.get(key).keySet());
    }

    /** 쪽 번호 말고도 글이 있는데 모두 걷히는 쪽의 수 */
    private long wholePages(Set<Key> hoisted) {
        List<Map<Integer, Key>> owners = owners(hoisted);
        return IntStream.range(0, pages.size())
                .filter(page -> owners.get(page).size() == pages.get(page).size())
                .filter(page -> owners.get(page).values().stream().anyMatch(key -> !onlyPage(key.text())))
                .count();
    }

    private String textWithout(Set<Key> hoisted, RunningLines other) {
        List<Map<Integer, Key>> owners = owners(hoisted);
        var head = new LinkedHashMap<Key, String>();
        var body =
                new StringBuilder(source.text().substring(0, source.pageStarts().getFirst()));
        for (int page = 0; page < pages.size(); page++) {
            List<String> lines = pages.get(page);
            for (int i = 0; i < lines.size(); i++) {
                Key key = owners.get(page).get(i);
                if (key == null) {
                    body.append(lines.get(i)).append('\n');
                } else if (!onlyPage(key.text())) {
                    head.putIfAbsent(key, shown(key, lines.get(i), other));
                }
            }
        }
        var result = new StringBuilder();
        head.values().forEach(line -> result.append(line).append('\n'));
        return result.append(body).toString();
    }

    /** 다른 버전에도 있는 줄만 쪽 번호를 뺀다. 한쪽에만 있으면 번호를 지우거나 붙인 것일 수 있어 그대로 보인다 */
    private static String shown(Key key, String line, RunningLines other) {
        return other.running.containsKey(key) ? key.text().replace(PAGE, "").replace(PAGE_COUNT, "") : line;
    }
}
