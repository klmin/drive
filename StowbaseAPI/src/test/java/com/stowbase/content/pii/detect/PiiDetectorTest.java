package com.stowbase.content.pii.detect;

import static org.assertj.core.api.Assertions.assertThat;

import com.stowbase.content.docai.extract.ExtractedText;
import com.stowbase.drive.resource.insight.PiiLevel;
import com.stowbase.drive.resource.insight.PiiType;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PiiDetectorTest {

    private final PiiDetector detector = PiiDetector.standard();

    /** 체크섬이 맞는 주민·외국인등록번호를 만든다(테스트 데이터) */
    static String residentNumber(String front, String backWithoutCheck) {
        String n = front + backWithoutCheck;
        int[] w = {2, 3, 4, 5, 6, 7, 8, 9, 2, 3, 4, 5};
        int sum = 0;
        for (int i = 0; i < 12; i++) {
            sum += (n.charAt(i) - '0') * w[i];
        }
        return front + "-" + backWithoutCheck + (11 - sum % 11) % 10;
    }

    private Map<PiiType, Integer> counts(String text) {
        return detector.detect(List.of(new TextSegment(0, text, 1))).counts();
    }

    @Test
    void residentNumber_withValidChecksum() {
        String rrn = residentNumber("900101", "123456");
        assertThat(counts("담당자 " + rrn + " 입니다")).containsExactly(Map.entry(PiiType.RRN, 1));
        assertThat(counts("붙여 쓴 " + rrn.replace("-", ""))).containsEntry(PiiType.RRN, 1);
    }

    @Test
    void 줄이_바뀌며_끊긴_번호는_이어서_위아래로_놓인_번호는_띄워서_찾는다() {
        String rrn = residentNumber("900101", "123456");
        char end = ExtractedText.LINE_END;
        for (int cut = 1; cut < rrn.length(); cut++) {
            String broken = rrn.substring(0, cut) + end + rrn.substring(cut);
            assertThat(counts("담당자 " + broken + " 입니다")).as(broken).containsExactly(Map.entry(PiiType.RRN, 1));
        }
        assertThat(counts(rrn.replace("-", "").substring(0, 6) + end + rrn.substring(7)))
                .containsEntry(PiiType.RRN, 1);
        assertThat(counts("4111-1111-11" + end + "11-1111")).containsExactly(Map.entry(PiiType.CARD, 1));
        assertThat(counts("hong@exam" + end + "ple.com")).containsExactly(Map.entry(PiiType.EMAIL, 1));

        assertThat(counts("548" + end + rrn + end + residentNumber("850315", "234567") + end + "685"))
                .containsExactly(Map.entry(PiiType.RRN, 2));
    }

    @Test
    void residentNumber_afterOct2020_withoutChecksum_needsHyphenAndContext() {
        String rrn = residentNumber("211015", "312345");
        String broken = rrn.substring(0, 13) + ((rrn.charAt(13) - '0' + 1) % 10); // 체크섬이 맞지 않는 뒷자리
        assertThat(counts("주민등록번호: " + broken)).containsEntry(PiiType.RRN, 1);
        assertThat(counts("문서번호: " + broken)).isEmpty();
        assertThat(counts("주민등록번호: " + broken.replace("-", ""))).isEmpty();
    }

    @Test
    void foreignerNumber() {
        assertThat(counts(residentNumber("850315", "512345"))).containsExactly(Map.entry(PiiType.FRN, 1));
    }

    @ParameterizedTest
    @ValueSource(strings = {"991332-1234567", "900230-1234567", "990101-9234567"})
    void residentNumber_invalidDateOrGender_isIgnored(String text) {
        assertThat(counts("주민등록번호 " + text)).doesNotContainKeys(PiiType.RRN, PiiType.FRN);
    }

    @Test
    void cardNumber_groupedNeedsLuhn() {
        assertThat(counts("4111 1111 1111 1111")).containsExactly(Map.entry(PiiType.CARD, 1));
        assertThat(counts("5555-5555-5555-4444")).containsEntry(PiiType.CARD, 1);
        assertThat(counts("3782 822463 10005")).containsEntry(PiiType.CARD, 1); // Amex 4-6-5
        assertThat(counts("4111 1111 1111 1112")).isEmpty(); // Luhn 실패
    }

    @Test
    void cardNumber_ungroupedNeedsContext() {
        assertThat(counts("주문번호 4111111111111111")).isEmpty();
        assertThat(counts("결제 카드 4111111111111111")).containsEntry(PiiType.CARD, 1);
    }

    @Test
    void accountNumber_needsContext() {
        assertThat(counts("신한은행 110-123-456789 (예금주 홍길동)")).containsExactly(Map.entry(PiiType.ACCOUNT, 1));
        assertThat(counts("입금 계좌 3333011234567")).containsEntry(PiiType.ACCOUNT, 1);
        assertThat(counts("주문번호 110-123-456789")).isEmpty();
        assertThat(counts("ISBN 978-89-1234-567-8")).isEmpty();
    }

    @Test
    void phoneNearBankWord_isPhoneNotAccount() {
        assertThat(counts("입금 확인 문의 010-1234-5678")).containsExactly(Map.entry(PiiType.PHONE, 1));
    }

    @Test
    void passport_needsContext() {
        assertThat(counts("여권번호 M12345678")).containsExactly(Map.entry(PiiType.PASSPORT, 1));
        assertThat(counts("Passport no. M123A4567")).containsEntry(PiiType.PASSPORT, 1);
        assertThat(counts("모델명 M12345678")).isEmpty();
    }

    @Test
    void driverLicense() {
        assertThat(counts("면허 11-12-123456-12")).containsExactly(Map.entry(PiiType.DRIVER, 1));
        assertThat(counts("면허 99-12-123456-12")).isEmpty();
    }

    @Test
    void phoneAndEmail() {
        assertThat(counts("010-1234-5678, +82 10 9876 5432, hong@example.co.kr"))
                .containsEntry(PiiType.PHONE, 2)
                .containsEntry(PiiType.EMAIL, 1);
    }

    @Test
    void ordinaryNumbers_areNotDetected() {
        assertThat(counts("2026-12-12 회의, 매출 1,234,567,890원, 사업자 123-45-67890, 전화 02-123-4567, 버전 1.4.7/28203"))
                .isEmpty();
    }

    @Test
    void overlappingChunks_countOnce() {
        String rrn = residentNumber("900101", "123456");
        String text = "앞부분 " + rrn + " 뒷부분";
        int split = text.indexOf(rrn) + rrn.length() + 2;
        var report = detector.detect(List.of(
                new TextSegment(0, text.substring(0, split), 1), new TextSegment(4, text.substring(4), 2))); // 겹치는 청크
        assertThat(report.counts()).containsExactly(Map.entry(PiiType.RRN, 1));
    }

    @Test
    void valueCutAtChunkBoundary_isCountedFromTheWholeOne() {
        String text = "연락처 010-1234-5678 끝";
        int cut = text.indexOf("5678") + 2;
        var report =
                detector.detect(List.of(new TextSegment(0, text.substring(0, cut), 1), new TextSegment(0, text, 1)));
        assertThat(report.counts()).containsExactly(Map.entry(PiiType.PHONE, 1));
    }

    @Test
    void firstPage_prefersHighType() {
        var report = detector.detect(
                List.of(new TextSegment(0, "문의 010-1234-5678", 1), new TextSegment(100, "카드 4111 1111 1111 1111", 3)));
        assertThat(report.firstPage()).isEqualTo(3);
    }

    @Test
    void nearestLabelOfAnotherNumber_wins() {
        assertThat(counts("송금 확인 후 발송, 송장번호 123456789012")).isEmpty();
        assertThat(counts("결제 완료, 거래번호 4111111111111111")).isEmpty();
        assertThat(counts("제품 시리얼 4111-1111-1111-1111")).isEmpty();
        assertThat(counts("법인등록번호 " + residentNumber("110111", "123456"))).isEmpty();
        assertThat(counts("결제 카드 4111-1111-1111-1111")).containsExactly(Map.entry(PiiType.CARD, 1));
    }

    @Test
    void bankShortName_countsOnlyRightBeforeTheNumber() {
        assertThat(counts("국민 123456-01-123456")).containsExactly(Map.entry(PiiType.ACCOUNT, 1));
        assertThat(counts("기업(110-123-456789)")).containsExactly(Map.entry(PiiType.ACCOUNT, 1));
        assertThat(counts("하나의 프로젝트 코드 1234567890")).isEmpty();
        assertThat(counts("우리 회사 사업자등록번호는 123-45-67890입니다")).isEmpty();
    }

    @Test
    void phoneAndDateShapes_areNotAccounts() {
        assertThat(counts("국민은행 고객센터 02-1234-5678")).isEmpty();
        assertThat(counts("우체국 031-123-4567")).isEmpty();
        assertThat(counts("입금 예정 20241212134500")).isEmpty();
    }

    @Test
    void koreanBarcode_needsContextToBeResidentNumber() {
        String barcode = "8801231000065"; // 880 + EAN-13 검증 통과, 주민번호(1988-01-23)로도 체크섬이 맞는 값
        assertThat(counts("주민 " + barcode)).containsExactly(Map.entry(PiiType.RRN, 1));
        assertThat(counts("상품 " + barcode)).isEmpty();
        assertThat(counts("홍길동 " + barcode)).isEmpty();
    }

    @Test
    void driverLicense_needsContext() {
        assertThat(counts("운전면허 11-12-123456-12")).containsExactly(Map.entry(PiiType.DRIVER, 1));
        assertThat(counts("문서 11-12-123456-12")).isEmpty();
    }

    @Test
    void countsDistinctValues_notOccurrences() {
        String signature = "홍길동 010-1234-5678 hong@example.com\n";
        assertThat(counts(signature.repeat(10) + "+82 10 1234 5678 HONG@example.com"))
                .containsExactlyInAnyOrderEntriesOf(Map.of(PiiType.PHONE, 1, PiiType.EMAIL, 1));
    }

    @Test
    void level() {
        assertThat(PiiReport.EMPTY.level(20)).isEqualTo(PiiLevel.NONE);
        assertThat(new PiiReport(Map.of(PiiType.EMAIL, 1), 1).level(20)).isEqualTo(PiiLevel.NONE);
        assertThat(new PiiReport(Map.of(PiiType.EMAIL, 5, PiiType.PHONE, 15), 1).level(20))
                .isEqualTo(PiiLevel.LOW);
        assertThat(new PiiReport(Map.of(PiiType.PHONE, 1, PiiType.RRN, 1), 1).level(20))
                .isEqualTo(PiiLevel.HIGH);
    }
}
