package com.thinkfree.drive.pii.share;

import com.thinkfree.drive.common.RepositoryTest;
import com.thinkfree.drive.global.security.CustomUserDetails;
import com.thinkfree.drive.pii.detect.PiiType;
import com.thinkfree.drive.pii.share.PiiExposureRepository.HighRiskFile;
import com.thinkfree.drive.user.entity.User;
import com.thinkfree.drive.user.enums.SignupType;
import com.thinkfree.drive.user.enums.UserStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

/**
 * 공유하려는 리소스의 고위험 결과 — 파일은 자신, 폴더는 휴지통 밖 하위 파일 전부의 '지금 내용'. 테넌트 1 에 직접 INSERT, 트랜잭션 롤백.
 */
@DisplayName("PiiExposureRepository — PostgreSQL Testcontainers")
class PiiExposureRepositoryTest extends RepositoryTest {

    private static final int TENANT = 1;
    private static final int ADMIN = 2;

    @Autowired
    private PiiExposureRepository repository;
    @Autowired
    private JdbcTemplate jdbc;

    private int owner;

    @BeforeEach
    void setUp() {
        CustomUserDetails details = Mockito.mock(CustomUserDetails.class);
        given(details.getUserSeq()).willReturn(ADMIN);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(details, null, List.of()));
        User u = User.createUser("pii-exposure", TENANT, null, SignupType.LOCAL, "노출", UserStatus.ACTIVE, 0L, 1, null, null, null);
        userRepository.insertUserWithSeatCheck(u, false, 0);
        owner = u.getUserSeq();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void 파일은_지금_내용의_HIGH_결과만_본다() {
        long high = file(null, "명단.xlsx", "k-high", false);
        long low = file(null, "연락처.txt", "k-low", false);
        long replaced = file(null, "보고서.pdf", "k-new", false);   // 옛 내용 k-old 는 HIGH 였지만 지금 내용은 검사 전
        long none = file(null, "메모.txt", "k-none", false);
        scan("k-high", high, "HIGH", "{\"RRN\": 2, \"PHONE\": 1}");
        scan("k-low", low, "LOW", "{\"PHONE\": 30}");
        scan("k-old", replaced, "HIGH", "{\"RRN\": 1}");
        scan("k-none", none, "NONE", "{}");

        assertThat(repository.findHighRisk(owner, high))
                .containsExactly(new HighRiskFile(high, "명단.xlsx", Map.of(PiiType.RRN, 2, PiiType.PHONE, 1)));
        assertThat(repository.findHighRisk(owner, low)).isEmpty();
        assertThat(repository.findHighRisk(owner, replaced)).isEmpty();
        assertThat(repository.findHighRisk(owner, none)).isEmpty();
    }

    @Test
    void 폴더는_휴지통_밖_하위_파일을_깊이와_상관없이_본다() {
        long root = folder(null, "인사");
        long sub = folder(root, "2026");
        long direct = file(root, "급여.xlsx", "k-1", false);
        long nested = file(sub, "명단.xlsx", "k-2", false);
        long trashed = file(sub, "옛 명단.xlsx", "k-3", true);
        long clean = file(sub, "공지.txt", "k-4", false);
        scan("k-1", direct, "HIGH", "{\"ACCOUNT\": 3}");
        scan("k-2", nested, "HIGH", "{\"RRN\": 5}");
        scan("k-3", trashed, "HIGH", "{\"RRN\": 9}");
        scan("k-4", clean, "NONE", "{}");

        assertThat(repository.findHighRisk(owner, root)).extracting(HighRiskFile::resourceSeq).containsExactly(direct, nested);
        assertThat(repository.findHighRisk(owner, sub)).extracting(HighRiskFile::resourceSeq).containsExactly(nested);
    }

    @Test
    void 다른_사용자의_같은_번호는_보지_않는다() {
        long mine = file(null, "명단.xlsx", "k-mine", false);
        scan("k-mine", mine, "HIGH", "{\"RRN\": 1}");

        assertThat(repository.findHighRisk(ADMIN, mine)).isEmpty();
    }

    private long folder(Long parent, String name) {
        return jdbc.queryForObject("""
                INSERT INTO tb_resource (user_seq, owner_seq, resource_type, parent_folder_seq, resource_name, full_path, register_user_seq)
                VALUES (?, ?, 'FOLDER', ?, ?, ?, ?) RETURNING resource_seq
                """, Long.class, owner, owner, parent, name, name + "/", owner);
    }

    private long file(Long parent, String name, String storageKey, boolean trashed) {
        return jdbc.queryForObject("""
                INSERT INTO tb_resource (user_seq, owner_seq, resource_type, parent_folder_seq, resource_name, resource_save_name, size_byte, is_delete, register_user_seq)
                VALUES (?, ?, 'FILE', ?, ?, ?, 1, ?, ?) RETURNING resource_seq
                """, Long.class, owner, owner, parent, name, storageKey, trashed ? "Y" : "N", owner);
    }

    private void scan(String contentKey, long resourceSeq, String level, String counts) {
        jdbc.update("""
                INSERT INTO tb_pii_scan (content_key, user_seq, resource_seq, level, counts, truncated, detector_version, scanned_date)
                VALUES (?, ?, ?, ?, ?::jsonb, false, 1, now())
                """, contentKey, owner, resourceSeq, level, counts);
    }
}
