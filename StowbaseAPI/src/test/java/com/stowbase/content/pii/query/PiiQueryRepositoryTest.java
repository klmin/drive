package com.stowbase.content.pii.query;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

import com.stowbase.common.RepositoryTest;
import com.stowbase.content.docai.model.DocumentIndexState;
import com.stowbase.content.pii.detect.PiiDetector;
import com.stowbase.content.pii.query.PiiQueryRepository.Cursor;
import com.stowbase.content.pii.query.PiiQueryRepository.HighFile;
import com.stowbase.drive.partition.PartitionKey;
import com.stowbase.drive.resource.insight.PiiLevel;
import com.stowbase.drive.resource.insight.PiiType;
import com.stowbase.identity.security.CustomUserDetails;
import com.stowbase.identity.user.entity.User;
import com.stowbase.identity.user.enums.SignupType;
import com.stowbase.identity.user.enums.UserStatus;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * 읽기 화면 조회 — 결과는 파일의 '지금 내용'(resource_save_name)에 붙은 것만 본다. 테넌트 1 에 직접 INSERT, 트랜잭션 롤백.
 * 테넌트에 다른 테스트의 파일이 있을 수 있어 집계는 넣기 전과의 차이로, 목록은 이 테스트 사용자 것만 본다.
 */
@DisplayName("PiiQueryRepository — PostgreSQL Testcontainers")
class PiiQueryRepositoryTest extends RepositoryTest {

    private static final int TENANT = 1;
    private static final int ADMIN = 2;

    @Autowired
    private PiiQueryRepository repository;

    @Autowired
    private JdbcTemplate jdbc;

    private int owner;
    private long folder;

    @BeforeEach
    void setUp() {
        CustomUserDetails details = Mockito.mock(CustomUserDetails.class);
        given(details.getUserSeq()).willReturn(ADMIN);
        SecurityContextHolder.getContext()
                .setAuthentication(new UsernamePasswordAuthenticationToken(details, null, List.of()));
        User u = User.createUser(
                "pii-query", TENANT, null, SignupType.LOCAL, "탐지", UserStatus.ACTIVE, 0L, 1, null, null, null);
        userRepository.insertUserWithSeatCheck(u, false, 0);
        owner = u.getUserSeq();
        folder = jdbc.queryForObject("""
                INSERT INTO tb_resource (user_seq, owner_seq, resource_type, resource_name, full_path, register_user_seq)
                VALUES (?, ?, 'FOLDER', '인사', '인사/', ?) RETURNING resource_seq
                """, Long.class, owner, owner, owner);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void 목록과_상세는_지금_내용의_결과만_본다() {
        long high = file("명단.xlsx", "k-high", false);
        long replaced = file("보고서.pdf", "k-new", false); // 옛 내용 k-old 는 HIGH 였지만 지금 내용은 검사 전
        long none = file("메모.txt", "k-none", false);
        scan("k-high", high, "HIGH", "{\"RRN\": 2}", 3, true, "2026-12-01 00:00:00");
        scan("k-old", replaced, "HIGH", "{\"RRN\": 1}", null, false, "2026-12-01 00:00:00");
        scan("k-none", none, "NONE", "{}", null, false, "2026-12-01 00:00:00");

        assertThat(repository.findCurrentLevels(List.of(key(high), key(replaced), key(none))))
                .containsOnly(Map.entry(key(high), PiiLevel.HIGH), Map.entry(key(none), PiiLevel.NONE));
        assertThat(repository.findCurrent(key(high))).hasValueSatisfying(f -> {
            assertThat(f.level()).isEqualTo(PiiLevel.HIGH);
            assertThat(f.counts()).containsExactly(Map.entry(PiiType.RRN, 2));
            assertThat(f.firstPage()).isEqualTo(3);
            assertThat(f.truncated()).isTrue();
        });
        assertThat(repository.findCurrent(key(replaced))).isEmpty();
    }

    @Test
    void 테넌트_집계는_휴지통_밖_파일을_등급별로_세고_결과가_없으면_UNSCANNED() {
        Map<String, Long> before = repository.countByLevelOfTenant(TENANT);
        scan("k-a", file("a.xlsx", "k-a", false), "HIGH", "{\"RRN\": 1}", null, false, "2026-12-01 00:00:00");
        scan("k-b", file("b.txt", "k-b", false), "LOW", "{\"PHONE\": 30}", null, false, "2026-12-01 00:00:00");
        file("c.txt", "k-c", false);
        scan(
                "k-d",
                file("d.xlsx", "k-d", true),
                "HIGH",
                "{\"RRN\": 1}",
                null,
                false,
                "2026-12-01 00:00:00"); // 휴지통 — 세지 않는다

        Map<String, Long> after = repository.countByLevelOfTenant(TENANT);

        assertThat(delta(before, after, "HIGH")).isEqualTo(1);
        assertThat(delta(before, after, "LOW")).isEqualTo(1);
        assertThat(delta(before, after, PiiQueryRepository.UNSCANNED)).isEqualTo(1);
    }

    @Test
    void 고위험_목록은_휴지통_밖만_최근_검사_순으로_커서를_넘긴다() {
        long older = file("old.xlsx", "k-1", false);
        long trashed = file("trash.xlsx", "k-2", true);
        long newest = file("new.xlsx", "k-3", false);
        long low = file("contacts.csv", "k-4", false);
        scan("k-1", older, "HIGH", "{\"CARD\": 1}", null, false, "2026-12-01 00:00:00");
        scan("k-2", trashed, "HIGH", "{\"RRN\": 1}", null, false, "2026-12-02 00:00:00");
        scan("k-3", newest, "HIGH", "{\"RRN\": 4, \"PHONE\": 2}", 1, false, "2026-12-03 00:00:00");
        scan("k-4", low, "LOW", "{\"PHONE\": 40}", null, false, "2026-12-04 00:00:00");

        List<HighFile> first = mine(repository.findHighOfTenant(TENANT, null, 100));
        assertThat(first).extracting(HighFile::resourceSeq).containsExactly(newest, older);
        assertThat(first.getFirst().folderPath()).isEqualTo("인사/");
        assertThat(first.getFirst().counts()).containsEntry(PiiType.RRN, 4).containsEntry(PiiType.PHONE, 2);

        HighFile head = first.getFirst();
        List<HighFile> next = mine(
                repository.findHighOfTenant(TENANT, new Cursor(head.scannedAt().toString(), head.resourceSeq()), 100));
        assertThat(next).extracting(HighFile::resourceSeq).containsExactly(older);
    }

    @Test
    void 백필_대상은_결과가_없고_본문을_얻을_수_있는_휴지통_밖_파일() {
        long unscanned = file("new.txt", "k-u", false);
        long extracted = file("text.pdf", "k-e", false); // 본문은 있는데 검사 전(탐지를 나중에 켬)
        long unsupported = file("movie.mp4", "k-x", false); // 문서 AI 가 처리했지만 본문이 없다 — 보내도 결과가 생기지 않는다
        long changed = file("image.png", "k-y2", false); // 옛 내용이 지원하지 않는 형식이었고 지금 내용은 새것
        long scanned = file("ok.txt", "k-s", false);
        long oldVersion = file("old.txt", "k-v", false); // 이전 판 탐지기의 결과
        file("trash.txt", "k-t", true);
        index(extracted, "k-e", "EXTRACTED");
        index(unsupported, "k-x", "UNSUPPORTED");
        index(changed, "k-y1", "UNSUPPORTED");
        scan("k-s", scanned, "NONE", "{}", null, false, "2026-12-01 00:00:00");
        jdbc.update("""
                INSERT INTO tb_pii_scan (content_key, user_seq, resource_seq, level, counts, truncated, detector_version, scanned_date)
                VALUES ('k-v', ?, ?, 'NONE', '{}', false, 0, now())
                """, owner, oldVersion);

        var targets = repository.findUnscannedFilesOfTenant(TENANT, null, 10_000).stream()
                .filter(k -> k.sharedByUserSeq() == owner)
                .toList();

        assertThat(targets).containsExactly(key(unscanned), key(extracted), key(changed), key(oldVersion));
        assertThat(repository.findUnscannedFilesOfTenant(TENANT, key(extracted), 10_000))
                .doesNotContain(key(unscanned), key(extracted));
    }

    @Test
    void 백필은_OCR_이면_읽을_수도_있는_그림을_다시_보낸다() {
        long image = file("scan.PNG", "o-1", false); // OCR 이 없던 때 올린 이미지
        long scannedPdf = file("scan.pdf", "o-2", false);
        long crashed = file("fax.tif", "o-3", false);
        long blank = file("photo.jpg", "o-4", false); // OCR 까지 했는데 글자가 없다
        long waiting = file("wait.png", "o-5", false); // 대기열에 있다 — 읽히면 검사된다
        long broken = file("broken.pdf", "o-6", false);
        long video = file("movie.mp4", "o-7", false);
        index(image, "o-1", "UNSUPPORTED");
        index(scannedPdf, "o-2", "FAILED", "EMPTY_TEXT");
        index(crashed, "o-3", "FAILED", "OCR_CRASHED");
        index(blank, "o-4", "FAILED", "OCR_EMPTY");
        index(waiting, "o-5", "PENDING");
        index(broken, "o-6", "FAILED", "PARSE_ERROR: x");
        index(video, "o-7", "UNSUPPORTED");

        assertThat(repository.findUnscannedFilesOfTenant(TENANT, null, 10_000).stream()
                        .filter(k -> k.sharedByUserSeq() == owner))
                .containsExactly(key(image), key(scannedPdf), key(crashed));
    }

    @Test
    void 백필은_옛_방식으로_추출한_PDF_와_다시_추출한_뒤_검사하지_않은_파일을_다시_보낸다() {
        String at = "2026-12-01 00:00:00";
        long oldPdf = file("old.PDF", "f-1", false);
        long oldText = file("old.docx", "f-2", false); // 추출 방식이 바뀌지 않은 형식
        long reextracted = file("new.pdf", "f-3", false);
        long failedPdf = file("broken.pdf", "f-4", false);
        index(oldPdf, "f-1", "INDEXED");
        index(oldText, "f-2", "INDEXED");
        index(reextracted, "f-3", "INDEXED");
        index(failedPdf, "f-4", "FAILED", "PARSE_ERROR: x");
        jdbc.update(
                "UPDATE tb_document_index SET text_format = ? WHERE user_seq = ? AND resource_seq = ?",
                DocumentIndexState.TEXT_FORMAT,
                owner,
                reextracted);
        scan("f-1", oldPdf, "NONE", "{}", null, false, at);
        scan("f-2", oldText, "NONE", "{}", null, false, at);
        scan("f-3", reextracted, "NONE", "{}", null, false, at);

        assertThat(repository.findUnscannedFilesOfTenant(TENANT, null, 10_000).stream()
                        .filter(k -> k.sharedByUserSeq() == owner))
                .containsExactly(key(oldPdf), key(reextracted));
    }

    @Test
    void 백필은_글꼴이_깨져_OCR_을_기다리는_PDF_의_저장해_둔_본문을_검사하게_한다() {
        String at = "2026-12-01 00:00:00";
        long waiting = file("broken.pdf", "p-1", false);
        long scanned = file("scanned.pdf", "p-2", false); // 저장해 둔 본문까지는 검사했다
        long dropped = file("dropped.pdf", "p-3", false); // 거기까지 검사한 뒤 탐지를 꺼 대기열에서 빠졌다
        index(waiting, "p-1", "PENDING");
        index(scanned, "p-2", "PENDING");
        jdbc.update(
                "UPDATE tb_document_index SET chunk_count = 1, text_format = ? WHERE user_seq = ?",
                DocumentIndexState.TEXT_FORMAT - 1,
                owner);
        scan("p-2", scanned, "NONE", "{}", null, true, at);
        scan("p-3", dropped, "NONE", "{}", null, true, at);
        jdbc.update(
                "UPDATE tb_pii_scan SET detector_version = ? WHERE content_key IN ('p-2', 'p-3')",
                PiiDetector.versionFor(DocumentIndexState.TEXT_FORMAT - 1));

        assertThat(repository.findUnscannedFilesOfTenant(TENANT, null, 10_000).stream()
                        .filter(k -> k.sharedByUserSeq() == owner))
                .containsExactly(key(waiting), key(dropped));
    }

    private long file(String name, String storageKey, boolean trashed) {
        return jdbc.queryForObject(
                """
                INSERT INTO tb_resource (user_seq, owner_seq, resource_type, parent_folder_seq, resource_name, ext, resource_save_name, size_byte, is_delete, register_user_seq)
                VALUES (?, ?, 'FILE', ?, ?, ?, ?, 1, ?, ?) RETURNING resource_seq
                """,
                Long.class,
                owner,
                owner,
                folder,
                name,
                name.substring(name.lastIndexOf('.') + 1),
                storageKey,
                trashed ? "Y" : "N",
                owner);
    }

    private void scan(
            String contentKey,
            long resourceSeq,
            String level,
            String counts,
            Integer firstPage,
            boolean truncated,
            String scannedAt) {
        jdbc.update(
                """
                INSERT INTO tb_pii_scan (content_key, user_seq, resource_seq, level, counts, first_page, truncated, detector_version, scanned_date)
                VALUES (?, ?, ?, ?, ?::jsonb, ?, ?, ?, ?)
                """,
                contentKey,
                owner,
                resourceSeq,
                level,
                counts,
                firstPage,
                truncated,
                PiiDetector.VERSION,
                Timestamp.from(Instant.parse(scannedAt.replace(' ', 'T') + "Z")));
    }

    private void index(long resourceSeq, String contentKey, String status) {
        index(resourceSeq, contentKey, status, null);
    }

    private void index(long resourceSeq, String contentKey, String status, String failReason) {
        jdbc.update("""
                INSERT INTO tb_document_index (user_seq, resource_seq, version_number, content_key, status, fail_reason, attempt, update_date)
                VALUES (?, ?, 1, ?, ?, ?, 1, now())
                """, owner, resourceSeq, contentKey, status, failReason);
    }

    private List<HighFile> mine(List<HighFile> files) {
        return files.stream().filter(f -> f.userSeq() == owner).toList();
    }

    private PartitionKey key(long resourceSeq) {
        return new PartitionKey(owner, resourceSeq);
    }

    private static long delta(Map<String, Long> before, Map<String, Long> after, String level) {
        return after.getOrDefault(level, 0L) - before.getOrDefault(level, 0L);
    }
}
