package com.stowbase.content.docai.compare;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 두 목록에서 같은 자리(짝)를 찾는다 — 양쪽에 한 번씩만 나오는 값을 기준점으로 잡아 나누고(patience diff), 기준점이 없는 구간은 최장 공통 부분으로 맞춘다.
 * <p>
 * 최장 공통 부분 표는 구간 하나에 {@link #MAX_TABLE}칸까지만 만든다. 넘는 구간은 맞추지 않고 통째로 바뀐 것으로 둔다
 * (거칠어질 뿐 변경을 빠뜨리지 않는다). 그래서 표에 드는 시간도 입력 길이에 비례한다.
 */
final class SequenceDiff {

    private static final int MAX_TABLE = 1_000_000;
    private static final int MAX_DEPTH = 64;

    /** 두 목록의 같은 구간 — before[start, start+length) 와 after[start, start+length) */
    record Match(int beforeStart, int afterStart, int length) {}

    private final int[] before;
    private final int[] after;
    private final int[] countBefore;
    private final int[] countAfter;
    private final int[] positionAfter;
    /** before 의 각 자리와 짝인 after 자리, 없으면 -1 */
    private final int[] pair;

    private SequenceDiff(int[] before, int[] after, int symbols) {
        this.before = before;
        this.after = after;
        this.countBefore = new int[symbols];
        this.countAfter = new int[symbols];
        this.positionAfter = new int[symbols];
        this.pair = new int[before.length];
        Arrays.fill(pair, -1);
    }

    /** @return 앞에서부터 겹치지 않는 같은 구간들 */
    static List<Match> matches(List<String> before, List<String> after) {
        Map<String, Integer> symbols = new HashMap<>();
        var diff = new SequenceDiff(encode(before, symbols), encode(after, symbols), symbols.size());
        diff.align(0, before.size(), 0, after.size(), 0);
        return diff.runs();
    }

    private static int[] encode(List<String> values, Map<String, Integer> symbols) {
        int[] encoded = new int[values.size()];
        int i = 0;
        for (String value : values) {
            Integer known = symbols.putIfAbsent(value, symbols.size());
            encoded[i++] = known == null ? symbols.size() - 1 : known;
        }
        return encoded;
    }

    private void align(int b, int bEnd, int a, int aEnd, int depth) {
        while (b < bEnd && a < aEnd && before[b] == after[a]) {
            pair[b++] = a++;
        }
        while (b < bEnd && a < aEnd && before[bEnd - 1] == after[aEnd - 1]) {
            pair[--bEnd] = --aEnd;
        }
        if (b == bEnd || a == aEnd) {
            return;
        }
        int[] anchors = depth < MAX_DEPTH ? anchors(b, bEnd, a, aEnd) : new int[0];
        if (anchors.length == 0) {
            alignByTable(b, bEnd, a, aEnd);
            return;
        }
        for (int anchor : anchors) {
            int target = pair[anchor];
            align(b, anchor, a, target, depth + 1);
            b = anchor + 1;
            a = target + 1;
        }
        align(b, bEnd, a, aEnd, depth + 1);
    }

    /** 양쪽 구간에 한 번씩만 나오는 값 중 순서가 어긋나지 않는 가장 긴 묶음(before 자리). 짝은 pair 에 적어 둔다 */
    private int[] anchors(int b, int bEnd, int a, int aEnd) {
        for (int i = b; i < bEnd; i++) {
            countBefore[before[i]]++;
        }
        for (int i = a; i < aEnd; i++) {
            countAfter[after[i]]++;
            positionAfter[after[i]] = i;
        }
        int[] unique = new int[Math.min(bEnd - b, aEnd - a)];
        int size = 0;
        for (int i = b; i < bEnd; i++) {
            if (countBefore[before[i]] == 1 && countAfter[before[i]] == 1) {
                unique[size++] = i;
            }
        }
        int[] targets = new int[size];
        for (int i = 0; i < size; i++) {
            targets[i] = positionAfter[before[unique[i]]];
        }
        for (int i = b; i < bEnd; i++) {
            countBefore[before[i]] = 0;
        }
        for (int i = a; i < aEnd; i++) {
            countAfter[after[i]] = 0;
        }
        int[] chosen = longestIncreasing(targets);
        int[] anchors = new int[chosen.length];
        for (int i = 0; i < chosen.length; i++) {
            anchors[i] = unique[chosen[i]];
            pair[anchors[i]] = targets[chosen[i]];
        }
        return anchors;
    }

    /** @return 값이 커지기만 하는 가장 긴 부분 수열의 자리들 */
    private static int[] longestIncreasing(int[] values) {
        int[] tails = new int[values.length];
        int[] previous = new int[values.length];
        int length = 0;
        for (int i = 0; i < values.length; i++) {
            int low = 0;
            int high = length;
            while (low < high) {
                int mid = (low + high) >>> 1;
                if (values[tails[mid]] < values[i]) {
                    low = mid + 1;
                } else {
                    high = mid;
                }
            }
            previous[i] = low == 0 ? -1 : tails[low - 1];
            tails[low] = i;
            length = Math.max(length, low + 1);
        }
        int[] result = new int[length];
        for (int i = length - 1, at = length == 0 ? -1 : tails[length - 1]; i >= 0; i--, at = previous[at]) {
            result[i] = at;
        }
        return result;
    }

    private void alignByTable(int b, int bEnd, int a, int aEnd) {
        int rows = bEnd - b;
        int columns = aEnd - a;
        long cells = (rows + 1L) * (columns + 1L);
        if (cells > MAX_TABLE) {
            return;
        }
        int width = columns + 1;
        int[] lengths = new int[(int) cells];
        for (int i = rows - 1; i >= 0; i--) {
            for (int j = columns - 1; j >= 0; j--) {
                lengths[i * width + j] = before[b + i] == after[a + j]
                        ? lengths[(i + 1) * width + j + 1] + 1
                        : Math.max(lengths[(i + 1) * width + j], lengths[i * width + j + 1]);
            }
        }
        for (int i = 0, j = 0; i < rows && j < columns; ) {
            if (before[b + i] == after[a + j]) {
                pair[b + i++] = a + j++;
            } else if (lengths[(i + 1) * width + j] >= lengths[i * width + j + 1]) {
                i++;
            } else {
                j++;
            }
        }
    }

    private List<Match> runs() {
        var runs = new ArrayList<Match>();
        for (int i = 0; i < pair.length; ) {
            if (pair[i] < 0) {
                i++;
                continue;
            }
            int start = i++;
            while (i < pair.length && pair[i] == pair[i - 1] + 1) {
                i++;
            }
            runs.add(new Match(start, pair[start], i - start));
        }
        return runs;
    }
}
