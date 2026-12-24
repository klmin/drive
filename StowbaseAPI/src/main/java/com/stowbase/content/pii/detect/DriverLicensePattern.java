package com.stowbase.content.pii.detect;

import com.stowbase.drive.resource.insight.PiiType;
import java.util.List;
import java.util.regex.Matcher;

/**
 * 운전면허번호 — {@code RR-YY-NNNNNN-NN}, 앞 두 자리는 지역코드(11~28). 같은 모양의 문서·관리번호가 지역코드를 우연히 맞추는 일이
 * 흔해(임의 번호의 20%) 문맥어가 있을 때만. 표에서는 머리글 바로 아래 값만 잡히지만, 파일 등급(HIGH)에는 한 건이면 된다
 */
final class DriverLicensePattern extends RegexPiiPattern {

    private static final List<String> CONTEXT = List.of("면허", "운전", "driver", "licen");

    DriverLicensePattern() {
        super(PiiType.DRIVER, "(?<![\\d-])(1[1-9]|2[0-8])-\\d{2}-\\d{6}-\\d{2}(?![\\d-])");
    }

    @Override
    boolean accept(Matcher m, CharSequence text) {
        return context(m, text, CONTEXT, List.of()) == Context.POSITIVE;
    }
}
