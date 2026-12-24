package com.stowbase.content.pii.measure;

import com.stowbase.drive.resource.insight.PiiType;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Function;

/**
 * 민감정보 탐지 측정용 합성 말뭉치 — 정답을 아는 문장을 시드 고정으로 만든다(docs/design/pii-detection-measurement.md).
 * <ul>
 *   <li>{@link Expect#DETECT}: 잡아야 하는 값. 재현율을 잰다</li>
 *   <li>{@link Expect#MISS_BY_DESIGN}: 규칙상 일부러 놓치는 값(문맥어 없는 계좌 등). 놓치는 비율을 확인만 한다</li>
 *   <li>{@link Expect#TRAP}: 개인정보가 아닌데 모양이 닮은 숫자. 무엇이든 잡히면 오탐이다</li>
 * </ul>
 * 진짜 번호는 하나도 없다 — 체크섬만 맞춘 임의 값이다.
 */
final class PiiCorpus {

    enum Expect {
        DETECT,
        MISS_BY_DESIGN,
        TRAP
    }

    /**
     * @param tolerance 함정이 잡혀도 되는 최대 비율(회귀 테스트 기준). 이름표 없는 함정은 모양·체크섬만으로는 가를 수 없어 남는 오탐이 있다
     */
    record Scenario(String name, PiiType type, Expect expect, Function<Random, String> generator, double tolerance) {}

    private static final String[] NAMES = {"김민준", "이서연", "박지호", "최수아", "정예준", "강하은", "조도윤", "윤지우"};
    /** 어느 유형의 문맥어도 들어 있지 않은 문장 */
    private static final String[] FILLERS = {
        "회의록을 첨부합니다.", "검토 후 회신 바랍니다.", "자세한 내용은 아래와 같습니다.", "일정은 추후 공지하겠습니다.", "변경 사항을 반영했습니다.", "참고 부탁드립니다."
    };

    private PiiCorpus() {}

    static List<Scenario> scenarios() {
        List<Scenario> s = new ArrayList<>();
        // ── 주민·외국인등록번호
        s.add(detect("주민: 체크섬 맞음, 하이픈, 문맥어 없음", PiiType.RRN, r -> name(r) + " " + rrn(r, true, true, false)));
        s.add(detect("주민: 체크섬 맞음, 붙여 씀, 문맥어 없음", PiiType.RRN, r -> name(r) + " " + rrn(r, true, false, false)));
        s.add(detect("주민: 2020-10 이후(임의 뒷자리), 하이픈, 문맥어", PiiType.RRN, r -> "주민등록번호: " + newRrn(r, true)));
        s.add(missByDesign("주민: 2020-10 이후, 하이픈, 문맥어 없음", PiiType.RRN, r -> name(r) + " " + newRrn(r, true)));
        s.add(missByDesign("주민: 2020-10 이후, 붙여 씀, 문맥어", PiiType.RRN, r -> "주민번호 " + newRrn(r, false)));
        s.add(detect("외국인: 체크섬 맞음, 하이픈", PiiType.FRN, r -> name(r) + " " + rrn(r, true, true, true)));
        // ── 카드
        s.add(detect("카드: 4자리 묶음(브랜드 섞음), 문맥어 없음", PiiType.CARD, r -> "번호 " + groupedCard(r)));
        s.add(detect("카드: 붙여 씀, 문맥어", PiiType.CARD, r -> "카드번호 " + card(r)));
        s.add(missByDesign("카드: 붙여 씀, 문맥어 없음", PiiType.CARD, r -> "번호 " + card(r)));
        // ── 여권·운전면허
        s.add(detect("여권: 문맥어", PiiType.PASSPORT, r -> "여권번호 " + passport(r)));
        s.add(missByDesign("여권: 문맥어 없음", PiiType.PASSPORT, r -> "번호 " + passport(r)));
        s.add(detect(
                "운전면허: 문맥어",
                PiiType.DRIVER,
                r -> pick(r, "운전면허 ", "면허번호: ", "Driver license ") + driver(r, 11 + r.nextInt(18))));
        s.add(missByDesign("운전면허: 문맥어 없음", PiiType.DRIVER, r -> name(r) + " " + driver(r, 11 + r.nextInt(18))));
        // ── 계좌
        s.add(detect(
                "계좌: 은행 형식별, 문맥어",
                PiiType.ACCOUNT,
                r -> pick(r, "입금 계좌 ", "예금주 " + name(r) + " ", "신한은행 ", "농협 ") + account(r)));
        s.add(detect("계좌: 은행 약칭이 바로 앞", PiiType.ACCOUNT, r -> pick(r, "국민 ", "우리 ", "하나 ", "기업(", "KB ") + account(r)));
        s.add(detect("계좌: 붙여 씀, 문맥어", PiiType.ACCOUNT, r -> "입금 계좌 " + digits(r, 11 + r.nextInt(3))));
        s.add(missByDesign("계좌: 문맥어 없음", PiiType.ACCOUNT, r -> "번호 " + account(r)));
        // ── LOW 유형
        s.add(detect("휴대전화: 형식 섞음", PiiType.PHONE, PiiCorpus::phone));
        s.add(detect(
                "이메일",
                PiiType.EMAIL,
                r -> "메일 user" + r.nextInt(100_000) + "@" + pick(r, "example.com", "corp.co.kr", "mail.net")));

        // ── 함정
        s.add(trap("사업자등록번호 + '우리 회사'", r -> "우리 회사 사업자등록번호는 " + bizNo(r) + "입니다"));
        s.add(trap("법인등록번호", r -> "법인등록번호 " + corpNo(r)));
        s.add(trap("상품 바코드(EAN-13, 880)", r -> "재고 목록 상품 바코드 " + ean13(r, "880") + " 수량 " + r.nextInt(100)));
        s.add(trap("은행 대표전화(유선)", r -> pick(r, "국민", "우리", "하나", "기업") + "은행 고객센터 " + landline(r)));
        s.add(trap("유선전화", r -> "대표전화 " + landline(r)));
        s.add(trap("'하나의' + 10~12자리 코드", r -> "하나의 프로젝트 코드 " + digits(r, 10 + r.nextInt(3))));
        s.add(trap("'국민연금' + 관리번호", r -> "국민연금 관리번호 " + digits(r, 3) + "-" + digits(r, 2) + "-" + digits(r, 6)));
        s.add(trap("결제 + 16자리 거래번호", r -> "결제 완료, 거래번호 " + pick(r, "4", "5", "9") + digits(r, 15)));
        s.add(trap(
                "제품 시리얼 4-4-4-4",
                r -> "제품 시리얼 " + digits(r, 4) + "-" + digits(r, 4) + "-" + digits(r, 4) + "-" + digits(r, 4)));
        s.add(trap("주문번호 13~14자리", r -> "주문번호 " + digits(r, 13 + r.nextInt(2))));
        s.add(trap("문서번호 2-2-6-2", r -> "문서번호 " + driver(r, 10 + r.nextInt(90))));
        s.add(trap("날짜·시각", r -> "입금 예정 " + date(r).toString().replace("-", "") + digits(r, 6)));
        s.add(trap("금액", r -> "입금액 " + String.format("%,d", r.nextInt(1_000_000_000)) + "원"));
        s.add(trap("ISBN-13", r -> "도서 결제 ISBN " + ean13(r, "97889")));
        s.add(trap("송장번호 12자리 + 송금", r -> "송금 확인 후 발송, 송장번호 " + digits(r, 12)));
        s.add(trap("모델명(여권 모양)", r -> "모델명 " + passport(r)));
        s.add(unlabeledTrap(
                "이름표 없는 4-4-4-4 코드",
                r -> "코드 " + digits(r, 4) + "-" + digits(r, 4) + "-" + digits(r, 4) + "-" + digits(r, 4)));
        s.add(unlabeledTrap("이름표 없는 상품 바코드(880)", r -> PiiCorpus.name(r) + " " + ean13(r, "880")));
        s.add(unlabeledTrap("이름표 없는 법인등록번호", r -> "(주)드라이브 " + corpNo(r)));
        s.add(unlabeledTrap("이름표 없는 2-2-6-2 번호", r -> "번호 " + driver(r, 10 + r.nextInt(90))));
        s.add(trap(
                "IP·버전",
                r -> "서버 10." + r.nextInt(256) + "." + r.nextInt(256) + "." + r.nextInt(256) + " 버전 2." + r.nextInt(20)
                        + "." + r.nextInt(10)));
        return s;
    }

    /** 앞뒤에 문맥어 없는 문장을 붙여 문서 속 한 문장처럼 만든다 */
    static String inSentence(Random r, String core) {
        return pick(r, FILLERS) + " " + core + " " + pick(r, FILLERS);
    }

    // ── 생성기

    static String rrn(Random r, boolean validChecksum, boolean hyphen, boolean foreigner) {
        LocalDate birth = LocalDate.of(1950 + r.nextInt(70), 1, 1).plusDays(r.nextInt(365));
        boolean old = birth.getYear() < 2000;
        int gender = (old ? 1 : 3) + r.nextInt(2) + (foreigner ? 4 : 0);
        String body = yymmdd(birth) + gender + digits(r, 5);
        int check = checksum(body, foreigner && r.nextBoolean());
        if (!validChecksum) {
            check = (check + 1 + r.nextInt(9)) % 10;
        }
        return body.substring(0, 6) + (hyphen ? "-" : "") + body.substring(6) + check;
    }

    /** 2020-10 이후 번호 — 뒷자리 6자리가 임의라 체크섬을 따르지 않는다 */
    static String newRrn(Random r, boolean hyphen) {
        LocalDate birth = LocalDate.of(2020, 10, 1).plusDays(r.nextInt(1500));
        return yymmdd(birth) + (hyphen ? "-" : "") + (3 + r.nextInt(2)) + digits(r, 6);
    }

    private static int checksum(String twelve, boolean foreignerOld) {
        int[] w = {2, 3, 4, 5, 6, 7, 8, 9, 2, 3, 4, 5};
        int sum = 0;
        for (int i = 0; i < 12; i++) {
            sum += (twelve.charAt(i) - '0') * w[i];
        }
        return ((foreignerOld ? 13 : 11) - sum % 11) % 10;
    }

    static String card(Random r) {
        return switch (r.nextInt(7)) {
            case 0 -> luhn(r, "4", 16);
            case 1 -> luhn(r, String.valueOf(51 + r.nextInt(5)), 16);
            case 2 -> luhn(r, String.valueOf(2221 + r.nextInt(500)), 16);
            case 3 -> luhn(r, pick(r, "34", "37"), 15);
            case 4 -> luhn(r, "35", 16);
            case 5 -> luhn(r, "9", 16);
            default -> luhn(r, "62", 16);
        };
    }

    static String groupedCard(Random r) {
        String n = card(r);
        String sep = pick(r, "-", " ");
        if (n.length() == 15) {
            return n.substring(0, 4) + sep + n.substring(4, 10) + sep + n.substring(10);
        }
        return n.substring(0, 4) + sep + n.substring(4, 8) + sep + n.substring(8, 12) + sep + n.substring(12);
    }

    private static String luhn(Random r, String prefix, int length) {
        String body = prefix + digits(r, length - 1 - prefix.length());
        for (int check = 0; check < 10; check++) {
            if (luhnValid(body + check)) {
                return body + check;
            }
        }
        throw new IllegalStateException();
    }

    static boolean luhnValid(String n) {
        int sum = 0;
        for (int i = 0; i < n.length(); i++) {
            int d = n.charAt(n.length() - 1 - i) - '0';
            if (i % 2 == 1) {
                d = d * 2 > 9 ? d * 2 - 9 : d * 2;
            }
            sum += d;
        }
        return sum % 10 == 0;
    }

    static String passport(Random r) {
        String letter = pick(r, "M", "S", "R", "G", "D");
        return r.nextBoolean()
                ? letter + digits(r, 8)
                : letter + digits(r, 3) + (char) ('A' + r.nextInt(26)) + digits(r, 4);
    }

    static String driver(Random r, int region) {
        return region + "-" + digits(r, 2) + "-" + digits(r, 6) + "-" + digits(r, 2);
    }

    /** 은행별 흔한 묶음: 국민 6-2-6, 신한 3-3-6, 우리 4-3-6, 농협 3-4-4-2, 카카오 4-2-7, 하나 3-6-5 */
    static String account(Random r) {
        int[][] shapes = {{6, 2, 6}, {3, 3, 6}, {4, 3, 6}, {3, 4, 4, 2}, {4, 2, 7}, {3, 6, 5}};
        int[] shape = shapes[r.nextInt(shapes.length)];
        List<String> parts = new ArrayList<>();
        for (int len : shape) {
            parts.add(digits(r, len));
        }
        return String.join("-", parts);
    }

    static String phone(Random r) {
        String mid = digits(r, 4);
        String last = digits(r, 4);
        return switch (r.nextInt(4)) {
            case 0 -> "010-" + mid + "-" + last;
            case 1 -> "010" + mid + last;
            case 2 -> "010." + mid + "." + last;
            default -> "+82 10-" + mid + "-" + last;
        };
    }

    static String landline(Random r) {
        return r.nextBoolean()
                ? "02-" + digits(r, 3 + r.nextInt(2)) + "-" + digits(r, 4)
                : "0" + (31 + r.nextInt(34)) + "-" + digits(r, 3 + r.nextInt(2)) + "-" + digits(r, 4);
    }

    /** 사업자등록번호 3-2-5 — 국세청 검증 규칙을 맞춘다 */
    static String bizNo(Random r) {
        String nine = digits(r, 9);
        int[] w = {1, 3, 7, 1, 3, 7, 1, 3, 5};
        int sum = 0;
        for (int i = 0; i < 9; i++) {
            sum += (nine.charAt(i) - '0') * w[i];
        }
        sum += (nine.charAt(8) - '0') * 5 / 10;
        String n = nine + (10 - sum % 10) % 10;
        return n.substring(0, 3) + "-" + n.substring(3, 5) + "-" + n.substring(5);
    }

    /** 법인등록번호 6-7 — 등기소(4)+종류(2)+일련번호(6)+검증(가중치 1,2 반복) */
    static String corpNo(Random r) {
        String twelve = pick(r, "1101", "1301", "1601", "1201", "1749") + pick(r, "11", "71", "81") + digits(r, 6);
        int sum = 0;
        for (int i = 0; i < 12; i++) {
            sum += (twelve.charAt(i) - '0') * (i % 2 == 0 ? 1 : 2);
        }
        String n = twelve + (10 - sum % 10) % 10;
        return n.substring(0, 6) + "-" + n.substring(6);
    }

    static String ean13(Random r, String prefix) {
        String twelve = prefix + digits(r, 12 - prefix.length());
        int sum = 0;
        for (int i = 0; i < 12; i++) {
            sum += (twelve.charAt(i) - '0') * (i % 2 == 0 ? 1 : 3);
        }
        return twelve + (10 - sum % 10) % 10;
    }

    static LocalDate date(Random r) {
        return LocalDate.of(2015, 1, 1).plusDays(r.nextInt(4000));
    }

    static String digits(Random r, int n) {
        StringBuilder b = new StringBuilder(n);
        for (int i = 0; i < n; i++) {
            b.append((char) ('0' + r.nextInt(10)));
        }
        return b.toString();
    }

    static String name(Random r) {
        return pick(r, NAMES);
    }

    @SafeVarargs
    static <T> T pick(Random r, T... options) {
        return options[r.nextInt(options.length)];
    }

    private static String yymmdd(LocalDate d) {
        return String.format("%02d%02d%02d", d.getYear() % 100, d.getMonthValue(), d.getDayOfMonth());
    }

    private static Scenario detect(String name, PiiType type, Function<Random, String> g) {
        return new Scenario(name, type, Expect.DETECT, g, 0);
    }

    private static Scenario missByDesign(String name, PiiType type, Function<Random, String> g) {
        return new Scenario(name, type, Expect.MISS_BY_DESIGN, g, 0);
    }

    /** 이름표(다른 번호라는 낱말)가 붙은 함정 — 걸러야 한다 */
    private static Scenario trap(String name, Function<Random, String> g) {
        return new Scenario(name, null, Expect.TRAP, g, 0.01);
    }

    /** 이름표 없는 함정 — 카드 Luhn(10%)·주민 체크섬(약 10%)을 우연히 맞추는 몫이 남는다(측정 4.1%, 3.2%) */
    private static Scenario unlabeledTrap(String name, Function<Random, String> g) {
        return new Scenario(name, null, Expect.TRAP, g, 0.06);
    }
}
