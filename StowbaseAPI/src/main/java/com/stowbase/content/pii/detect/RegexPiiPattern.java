package com.stowbase.content.pii.detect;

import com.stowbase.drive.resource.insight.PiiType;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 정규식으로 후보를 찾고 {@link #accept} 로 검증한다. 문맥어가 필요한 유형은 앞뒤 {@value #CONTEXT_WINDOW}자 안에서 찾는다.
 */
abstract class RegexPiiPattern implements PiiPattern {

    static final int CONTEXT_WINDOW = 20;

    private final PiiType type;
    private final Pattern pattern;

    RegexPiiPattern(PiiType type, String regex) {
        this.type = type;
        this.pattern = Pattern.compile(regex);
    }

    @Override
    public final PiiType type() {
        return type;
    }

    @Override
    public final List<PiiMatch> find(CharSequence text) {
        List<PiiMatch> found = new ArrayList<>();
        Matcher m = pattern.matcher(text);
        while (m.find()) {
            if (accept(m, text)) {
                found.add(new PiiMatch(type, m.start(), m.end()));
            }
        }
        return found;
    }

    abstract boolean accept(Matcher m, CharSequence text);

    /** 앞뒤 창 안의 문맥 판정 */
    enum Context {
        POSITIVE,
        NEGATIVE,
        NONE
    }

    /**
     * 앞뒤 {@value #CONTEXT_WINDOW}자 안의 문맥어로 판정한다.
     * 값 앞에서 <b>가장 가까운 문맥어가 부정 문맥어</b>(다른 번호의 이름표)면 NEGATIVE — '송금 확인 후 발송, 송장번호 …'에서
     * 먼 '송금'보다 가까운 '송장'이 이긴다. 그다음 앞뒤 어디든 긍정 문맥어가 있으면 POSITIVE.
     */
    static Context context(Matcher m, CharSequence text, List<String> positive, List<String> negative) {
        String before = lower(text.subSequence(Math.max(0, m.start() - CONTEXT_WINDOW), m.start()));
        int nearestPositive = nearestEnd(before, positive);
        if (nearestEnd(before, negative) > nearestPositive) {
            return Context.NEGATIVE;
        }
        if (nearestPositive >= 0) {
            return Context.POSITIVE;
        }
        String after = lower(text.subSequence(m.end(), Math.min(text.length(), m.end() + CONTEXT_WINDOW)));
        return positive.stream().anyMatch(after::contains) ? Context.POSITIVE : Context.NONE;
    }

    /** 낱말이 끝나는 가장 늦은 위치(없으면 -1) */
    private static int nearestEnd(String window, List<String> keywords) {
        int nearest = -1;
        for (String k : keywords) {
            int at = window.lastIndexOf(k);
            if (at >= 0) {
                nearest = Math.max(nearest, at + k.length());
            }
        }
        return nearest;
    }

    /** 값 바로 앞(공백·쌍점·괄호를 건너뛰고)이 낱말 중 하나로 끝나는지 — 흔한 낱말이기도 한 은행 약칭('국민', '우리')용 */
    static boolean precededBy(Matcher m, CharSequence text, List<String> words) {
        int end = m.start();
        while (end > 0 && " \t:：(（".indexOf(text.charAt(end - 1)) >= 0) {
            end--;
        }
        String before = lower(text.subSequence(Math.max(0, end - 8), end));
        return words.stream().anyMatch(before::endsWith);
    }

    private static String lower(CharSequence s) {
        return s.toString().toLowerCase(Locale.ROOT);
    }

    static String digits(CharSequence s) {
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '0' && c <= '9') {
                b.append(c);
            }
        }
        return b.toString();
    }
}
