package com.stowbase.content.pii.detect;

import com.stowbase.drive.resource.insight.PiiType;
import java.util.List;
import java.util.regex.Matcher;

/**
 * 카드번호 — 13~19자리, 4자리 묶음(공백·하이픈)과 Amex 4-6-5 묶음 허용. Luhn 과 알려진 앞자리(BIN)를 본다.
 * 구분자 없이 붙은 숫자는 주문·송장 번호가 Luhn 을 우연히 통과하는 경우가 있어 문맥어가 있을 때만.
 * 묶음이어도 앞에서 가장 가까운 이름표가 다른 번호(시리얼·거래번호·ISBN 등)면 버린다 — 임의 숫자의 10%가 Luhn 을 통과한다.
 */
final class CardNumberPattern extends RegexPiiPattern {

    private static final List<String> CONTEXT = List.of("카드", "결제", "card", "visa", "master", "amex", "credit");
    private static final List<String> NOT_THIS = List.of(
            "거래번호", "주문", "승인번호", "시리얼", "일련번호", "serial", "제품 키", "라이선스", "license", "isbn", "송장", "바코드", "관리번호",
            "계좌");

    CardNumberPattern() {
        super(
                PiiType.CARD,
                "(?<![\\d-])(?:\\d{4}(?:[ -]?\\d{4}){2}[ -]?\\d{1,7}|\\d{4}[ -]\\d{6}[ -]\\d{5})(?![\\d-])");
    }

    @Override
    boolean accept(Matcher m, CharSequence text) {
        String number = digits(m.group());
        if (number.length() < 13 || number.length() > 19 || !knownPrefix(number) || !luhn(number)) {
            return false;
        }
        boolean grouped = m.group().length() > number.length();
        return switch (context(m, text, CONTEXT, NOT_THIS)) {
            case POSITIVE -> true;
            case NEGATIVE -> false;
            case NONE -> grouped;
        };
    }

    private static boolean knownPrefix(String n) {
        int two = Integer.parseInt(n.substring(0, 2));
        int four = Integer.parseInt(n.substring(0, 4));
        return n.charAt(0) == '4' // Visa
                || (two >= 51 && two <= 55) // Mastercard
                || (four >= 2221 && four <= 2720) // Mastercard 2-series
                || two == 34
                || two == 37 // Amex
                || two == 35 // JCB
                || two == 36
                || two == 30
                || two == 38 // Diners
                || n.charAt(0) == '6' // Discover·UnionPay
                || n.charAt(0) == '9'; // 국내 전용(BC 등)
    }

    static boolean luhn(String n) {
        int sum = 0;
        boolean twice = false;
        for (int i = n.length() - 1; i >= 0; i--) {
            int d = n.charAt(i) - '0';
            if (twice) {
                d *= 2;
                if (d > 9) {
                    d -= 9;
                }
            }
            sum += d;
            twice = !twice;
        }
        return sum % 10 == 0;
    }
}
