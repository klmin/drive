package com.stowbase.content.pii.detect;

import com.stowbase.drive.resource.insight.PiiType;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.List;
import java.util.regex.Matcher;

/**
 * 계좌번호 — 은행마다 형식이 달라 숫자 모양만으로는 주문번호·전화번호와 구분되지 않는다. 문맥어가 반드시 있어야 한다.
 * 숫자 10~14자리(하이픈 묶음 허용).
 * <ul>
 *   <li>휴대전화·유선전화 모양, 날짜(YYYYMMDD)로 시작하는 붙여 쓴 숫자(시각·주문번호)는 제외한다</li>
 *   <li>'국민', '우리', '하나', '기업' 같은 은행 약칭은 흔한 낱말이기도 해서 값 바로 앞에 붙어 있을 때만 문맥어로 친다</li>
 *   <li>값 앞에서 가장 가까운 이름표가 다른 번호(송장·사업자·고객센터 등)면 버린다</li>
 * </ul>
 */
final class AccountNumberPattern extends RegexPiiPattern {

    private static final List<String> CONTEXT =
            List.of("계좌", "입금", "송금", "예금주", "은행", "뱅크", "농협", "신한", "새마을", "우체국", "신협", "account", "bank");
    private static final List<String> BANK_NAMES =
            List.of("국민", "우리", "하나", "기업", "수협", "씨티", "산업", "부산", "대구", "광주", "경남", "전북", "제주", "kb", "nh", "sc");
    private static final List<String> NOT_THIS = List.of(
            "송장", "주문", "사업자", "등록번호", "관리번호", "회원번호", "고객번호", "거래번호", "승인", "고객센터", "대표", "전화", "문의", "연락처", "tel",
            "fax", "팩스", "카드");

    AccountNumberPattern() {
        super(PiiType.ACCOUNT, "(?<![\\d-])\\d{2,6}(?:-\\d{2,7}){1,3}(?![\\d-])|(?<![\\d-])\\d{10,14}(?![\\d-])");
    }

    @Override
    boolean accept(Matcher m, CharSequence text) {
        String value = m.group();
        String number = digits(value);
        if (number.length() < 10
                || number.length() > 14
                || number.matches("01[016789]\\d{7,8}")
                || value.matches("0(?:2|[3-6][1-5]|[5-8]0\\d?)-\\d{3,4}-\\d{4}")
                || (value.equals(number) && startsWithDate(number))) {
            return false;
        }
        return switch (context(m, text, CONTEXT, NOT_THIS)) {
            case POSITIVE -> true;
            case NEGATIVE -> false;
            case NONE -> precededBy(m, text, BANK_NAMES);
        };
    }

    private static boolean startsWithDate(String n) {
        int year = Integer.parseInt(n.substring(0, 4));
        if (year < 1990 || year > 2099) {
            return false;
        }
        try {
            LocalDate.of(year, Integer.parseInt(n.substring(4, 6)), Integer.parseInt(n.substring(6, 8)));
            return true;
        } catch (DateTimeException e) {
            return false;
        }
    }
}
