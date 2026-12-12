package com.thinkfree.drive.pii.detect;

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

    static boolean hasContext(Matcher m, CharSequence text, List<String> keywords) {
        String around = (text.subSequence(Math.max(0, m.start() - CONTEXT_WINDOW), m.start()) + " "
                + text.subSequence(m.end(), Math.min(text.length(), m.end() + CONTEXT_WINDOW))).toLowerCase(Locale.ROOT);
        return keywords.stream().anyMatch(around::contains);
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
