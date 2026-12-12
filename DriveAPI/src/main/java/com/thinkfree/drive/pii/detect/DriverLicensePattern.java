package com.thinkfree.drive.pii.detect;

import java.util.regex.Matcher;

/** 운전면허번호 — {@code RR-YY-NNNNNN-NN}, 앞 두 자리는 지역코드(11~28) */
final class DriverLicensePattern extends RegexPiiPattern {

    DriverLicensePattern() {
        super(PiiType.DRIVER, "(?<![\\d-])(1[1-9]|2[0-8])-\\d{2}-\\d{6}-\\d{2}(?![\\d-])");
    }

    @Override
    boolean accept(Matcher m, CharSequence text) {
        return true;
    }
}
