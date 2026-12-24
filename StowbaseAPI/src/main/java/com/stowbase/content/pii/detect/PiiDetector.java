package com.stowbase.content.pii.detect;

import com.stowbase.content.docai.extract.ExtractedText;
import com.stowbase.drive.resource.insight.PiiLevel;
import com.stowbase.drive.resource.insight.PiiType;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.IntUnaryOperator;
import java.util.stream.IntStream;

/**
 * 조각(청크)들에서 개인정보를 찾아 유형별로 센다(docs/design/pii-detection.md §2).
 * <ul>
 *   <li>위치를 문서 전체 기준으로 바꿔, 겹치는 청크에서 두 번 잡힌 값을 한 번만 센다</li>
 *   <li>같은 자리를 여러 유형이 잡으면 {@link PiiType} 선언 순서가 앞선 것, 같은 유형이면 긴 것을 남긴다
 *       (청크 경계에서 잘린 조각보다 다음 청크의 온전한 값)</li>
 *   <li>건수는 <b>서로 다른 값</b>의 수다 — 답장마다 반복되는 서명이 연락처 명단처럼 세어지지 않게. 값은 세는 동안 메모리에만 있다</li>
 *   <li>PDF 의 줄 끝({@link ExtractedText#LINE_END})은 띄운 글과 이은 글을 모두 본다 — 번호 중간에서 줄이 바뀌면 이어야 보이고,
 *       숫자가 위아래로 놓인 표에서는 띄워야 보인다</li>
 * </ul>
 * 상태가 없어 여러 스레드가 같이 쓴다.
 */
public final class PiiDetector {

    /** 탐지 규칙 판 — 규칙을 바꾸면 올린다. 판이 낮은 결과는 백필로 다시 검사한다 */
    public static final int VERSION = 2; // 2: 부정 문맥어·은행 약칭·바코드 규칙, 서로 다른 값으로 세기

    /** 결과에 남기는 판 — 규칙이나 본문 추출 방식(textFormat, 1부터) 어느 쪽이 올라도 커져 다시 검사한다 */
    public static int versionFor(int textFormat) {
        return VERSION + textFormat - 1;
    }

    private static final Comparator<Located> PRIORITY = Comparator.<Located>comparingInt(
                    l -> l.match().type().ordinal())
            .thenComparing(l -> l.match().end() - l.match().start(), Comparator.reverseOrder())
            .thenComparingInt(l -> l.match().start());

    private final List<PiiPattern> patterns;

    public PiiDetector(List<PiiPattern> patterns) {
        this.patterns = List.copyOf(patterns);
    }

    public static PiiDetector standard() {
        return new PiiDetector(List.of(
                ResidentNumberPattern.resident(),
                ResidentNumberPattern.foreigner(),
                new DriverLicensePattern(),
                new PassportPattern(),
                new CardNumberPattern(),
                new AccountNumberPattern(),
                new PhonePattern(),
                new EmailPattern()));
    }

    public PiiReport detect(List<TextSegment> segments) {
        List<Located> candidates = new ArrayList<>();
        for (TextSegment segment : segments) {
            String text = segment.text();
            find(text.replace(ExtractedText.LINE_END, ' '), IntUnaryOperator.identity(), segment, candidates);
            if (text.indexOf(ExtractedText.LINE_END) >= 0) {
                int[] kept = IntStream.range(0, text.length())
                        .filter(i -> text.charAt(i) != ExtractedText.LINE_END)
                        .toArray();
                String joined = text.replace(String.valueOf(ExtractedText.LINE_END), "");
                find(joined, i -> kept[i], segment, candidates);
            }
        }
        candidates.sort(PRIORITY);

        NavigableMap<Integer, Located> kept = new TreeMap<>();
        for (Located c : candidates) {
            if (!overlapsKept(kept, c.match())) {
                kept.put(c.match().start(), c);
            }
        }
        return report(kept.values());
    }

    /** @param position 살펴보는 글(text)의 글자 위치 → 조각에서의 위치 */
    private void find(String text, IntUnaryOperator position, TextSegment segment, List<Located> found) {
        for (PiiPattern pattern : patterns) {
            for (PiiMatch match : pattern.find(text)) {
                var original = new PiiMatch(
                        match.type(), position.applyAsInt(match.start()), position.applyAsInt(match.end() - 1) + 1);
                String value = normalize(match.type(), text.substring(match.start(), match.end()));
                found.add(new Located(original.shift(segment.offset()), value, segment.pageNo()));
            }
        }
    }

    private static boolean overlapsKept(NavigableMap<Integer, Located> kept, PiiMatch match) {
        var before = kept.floorEntry(match.start());
        var after = kept.ceilingEntry(match.start());
        return (before != null && before.getValue().match().overlaps(match))
                || (after != null && after.getValue().match().overlaps(match));
    }

    private static PiiReport report(Iterable<Located> kept) {
        Map<PiiType, Set<String>> values = new EnumMap<>(PiiType.class);
        Integer firstHighPage = null;
        Integer firstPage = null;
        for (Located l : kept) { // 위치 순
            values.computeIfAbsent(l.match().type(), t -> new HashSet<>()).add(l.value());
            if (firstPage == null) {
                firstPage = l.pageNo();
            }
            if (firstHighPage == null && l.match().type().level() == PiiLevel.HIGH) {
                firstHighPage = l.pageNo();
            }
        }
        if (values.isEmpty()) {
            return PiiReport.EMPTY;
        }
        Map<PiiType, Integer> counts = new EnumMap<>(PiiType.class);
        values.forEach((type, distinct) -> counts.put(type, distinct.size()));
        return new PiiReport(counts, firstHighPage != null ? firstHighPage : firstPage);
    }

    /** 같은 값의 다른 표기(하이픈·공백·대소문자)를 하나로 — 이메일 말고는 숫자만 남긴다(여권은 문자 포함) */
    private static String normalize(PiiType type, String raw) {
        return switch (type) {
            case EMAIL, PASSPORT -> raw.toLowerCase(Locale.ROOT);
            case PHONE -> {
                String digits = raw.replaceAll("\\D", "");
                yield digits.startsWith("82") ? "0" + digits.substring(2) : digits;
            }
            default -> raw.replaceAll("\\D", "");
        };
    }

    private record Located(PiiMatch match, String value, Integer pageNo) {}
}
