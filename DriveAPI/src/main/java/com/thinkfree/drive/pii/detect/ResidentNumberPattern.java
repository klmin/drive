package com.thinkfree.drive.pii.detect;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.List;
import java.util.regex.Matcher;

/**
 * 주민등록번호(성별 자리 1~4)·외국인등록번호(5~8) — {@code YYMMDD-GNNNNNN}.
 * <ul>
 *   <li>생년월일이 실제 날짜여야 한다</li>
 *   <li>체크섬이 맞으면 확정. 2020-10 이후 번호는 뒷자리가 임의라 체크섬이 안 맞을 수 있다 —
 *       그때는 하이픈으로 나뉘어 있고 문맥어가 있을 때만 잡는다</li>
 * </ul>
 */
final class ResidentNumberPattern extends RegexPiiPattern {

    private static final List<String> CONTEXT = List.of("주민", "등록번호", "생년월일", "외국인", "rrn", "resident", "registration");
    private static final int[] WEIGHTS = {2, 3, 4, 5, 6, 7, 8, 9, 2, 3, 4, 5};

    private final boolean foreigner;

    private ResidentNumberPattern(PiiType type, boolean foreigner) {
        super(type, "(?<![\\d-])(\\d{6})(\\s?-\\s?)?([" + (foreigner ? "5-8" : "1-4") + "]\\d{6})(?![\\d-])");
        this.foreigner = foreigner;
    }

    static ResidentNumberPattern resident() {
        return new ResidentNumberPattern(PiiType.RRN, false);
    }

    static ResidentNumberPattern foreigner() {
        return new ResidentNumberPattern(PiiType.FRN, true);
    }

    @Override
    boolean accept(Matcher m, CharSequence text) {
        String number = m.group(1) + m.group(3);
        if (!validBirthDate(number)) {
            return false;
        }
        return validChecksum(number) || (m.group(2) != null && hasContext(m, text, CONTEXT));
    }

    private static boolean validBirthDate(String n) {
        int century = switch (n.charAt(6)) {
            case '1', '2', '5', '6' -> 1900;
            default -> 2000;
        };
        try {
            LocalDate birth = LocalDate.of(century + Integer.parseInt(n.substring(0, 2)),
                    Integer.parseInt(n.substring(2, 4)), Integer.parseInt(n.substring(4, 6)));
            return !birth.isAfter(LocalDate.now());
        } catch (DateTimeException e) {
            return false;
        }
    }

    private boolean validChecksum(String n) {
        int sum = 0;
        for (int i = 0; i < WEIGHTS.length; i++) {
            sum += (n.charAt(i) - '0') * WEIGHTS[i];
        }
        int check = n.charAt(12) - '0';
        // 외국인등록번호의 옛 규칙은 11 이 아니라 13 에서 뺀다
        return check == (11 - sum % 11) % 10 || (foreigner && check == (13 - sum % 11) % 10);
    }
}
