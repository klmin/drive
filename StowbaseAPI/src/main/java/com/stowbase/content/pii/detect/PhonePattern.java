package com.stowbase.content.pii.detect;

import com.stowbase.drive.resource.insight.PiiType;
import java.util.regex.Matcher;

/** 휴대전화 — {@code 010-1234-5678}, {@code +82 10 1234 5678} */
final class PhonePattern extends RegexPiiPattern {

    PhonePattern() {
        super(PiiType.PHONE, "(?<![\\d+])(?:\\+82[-. ]?|0)1[016789][-. ]?\\d{3,4}[-. ]?\\d{4}(?![\\d-])");
    }

    @Override
    boolean accept(Matcher m, CharSequence text) {
        return true;
    }
}
