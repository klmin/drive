package com.thinkfree.drive.pii.detect;

import java.util.List;
import java.util.regex.Matcher;

/**
 * 계좌번호 — 은행마다 형식이 달라 숫자 모양만으로는 주문번호·전화번호와 구분되지 않는다. 문맥어가 반드시 있어야 한다.
 * 숫자 10~14자리(하이픈 묶음 허용). 휴대전화 모양(01X-XXXX-XXXX)은 제외한다.
 */
final class AccountNumberPattern extends RegexPiiPattern {

    private static final List<String> CONTEXT = List.of("계좌", "입금", "송금", "예금주", "은행", "농협", "국민", "신한", "우리",
            "하나", "기업", "카카오뱅크", "토스뱅크", "새마을", "우체국", "account", "bank");

    AccountNumberPattern() {
        super(PiiType.ACCOUNT, "(?<![\\d-])\\d{2,6}(?:-\\d{2,7}){1,3}(?![\\d-])|(?<![\\d-])\\d{10,14}(?![\\d-])");
    }

    @Override
    boolean accept(Matcher m, CharSequence text) {
        String number = digits(m.group());
        if (number.length() < 10 || number.length() > 14 || number.matches("01[016789]\\d{7,8}")) {
            return false;
        }
        return hasContext(m, text, CONTEXT);
    }
}
