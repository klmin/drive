package com.stowbase.content.pii.detect;

import com.stowbase.drive.resource.insight.PiiType;
import java.util.List;
import java.util.regex.Matcher;

/** 여권번호 — {@code M12345678}, 차세대 {@code M123A4567}. 형식이 흔한 코드와 겹쳐 문맥어가 있을 때만 */
final class PassportPattern extends RegexPiiPattern {

    private static final List<String> CONTEXT = List.of("여권", "passport");

    PassportPattern() {
        super(PiiType.PASSPORT, "(?<![A-Za-z0-9])[MSRGDmsrgd](?:\\d{8}|\\d{3}[A-Za-z]\\d{4})(?![A-Za-z0-9])");
    }

    @Override
    boolean accept(Matcher m, CharSequence text) {
        return context(m, text, CONTEXT, List.of()) == Context.POSITIVE;
    }
}
