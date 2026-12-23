package com.thinkfree.drive.download;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.thinkfree.drive.application.resource.ResourceDownloadUseCase;
import com.thinkfree.drive.common.DriveFixtures;
import com.thinkfree.drive.common.DriveIntegrationTest;
import com.thinkfree.drive.download.service.DownloadTokenService;
import com.thinkfree.drive.download.token.MultiDownloadPayload;
import com.thinkfree.drive.global.exception.ApiRuntimeException;
import com.thinkfree.drive.global.exception.ErrorCode;
import com.thinkfree.drive.global.exception.GlobalErrorCode;
import com.thinkfree.drive.global.security.TenantContext;
import com.thinkfree.drive.permission.enums.PermissionErrorCode;
import com.thinkfree.drive.user.enums.RoleType;
import java.util.LinkedHashSet;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

@DriveIntegrationTest
@Transactional
@DisplayName("여러 항목 zip 링크 — 쓸 때 요청자의 계정·역할과 테넌트 주소를 다시 확인한다")
class MultiDownloadLinkAccessTest {

    private static final String IP = "203.0.113.7";

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private DownloadTokenService tokens;

    @Autowired
    private ResourceDownloadUseCase resources;

    private int user;
    private long file;
    private String token;

    @BeforeEach
    void issueLink() {
        var fixtures = DriveFixtures.of(jdbc);
        user = fixtures.user(DriveFixtures.DEFAULT_TENANT, RoleType.USER, "링크 주인");
        file = fixtures.file(user, null, "report.txt");
        token = linkIssuedTo(user);
    }

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("자기 테넌트 주소면 받을 수 있다")
    void ownTenant() {
        TenantContext.set(DriveFixtures.DEFAULT_TENANT);

        assertThatCode(() -> resources.downloadMultiByToken(token, IP)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("다른 테넌트 주소면 거절")
    void otherTenant() {
        TenantContext.set(DriveFixtures.DEFAULT_TENANT + 1);

        assertRejected(token, GlobalErrorCode.INVALID_USER);
    }

    @Test
    @DisplayName("익명 링크도 파일 주인의 테넌트 주소면 받을 수 있다")
    void anonymousOnOwnerTenant() {
        TenantContext.set(DriveFixtures.DEFAULT_TENANT);

        assertThatCode(() -> resources.downloadMultiByToken(linkIssuedTo(DriveFixtures.ANONYMOUS), IP))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("익명 링크를 파일 주인과 다른 테넌트 주소로 열면 거절")
    void anonymousOnOtherTenant() {
        TenantContext.set(DriveFixtures.DEFAULT_TENANT + 1);

        assertRejected(linkIssuedTo(DriveFixtures.ANONYMOUS), GlobalErrorCode.INVALID_USER);
    }

    @Test
    @DisplayName("발급 뒤 USER 역할이 회수되면 거절")
    void revokedUserRole() {
        TenantContext.set(DriveFixtures.DEFAULT_TENANT);
        jdbc.update("UPDATE tb_user_role SET role_type = 'ADMIN' WHERE user_seq = ?", user);

        assertRejected(token, PermissionErrorCode.ACCESS_DENIED);
    }

    @Test
    @DisplayName("발급 뒤 계정이 비활성화되면 거절")
    void inactiveAccount() {
        TenantContext.set(DriveFixtures.DEFAULT_TENANT);
        jdbc.update("UPDATE tb_user SET status = 'INACTIVE' WHERE user_seq = ?", user);

        assertRejected(token, PermissionErrorCode.ACCESS_DENIED);
    }

    private String linkIssuedTo(int requestUserSeq) {
        return tokens.createSignedUrlForMulti(
                new LinkedHashSet<>(List.of(new MultiDownloadPayload.DownloadItem(user, file))), requestUserSeq);
    }

    private void assertRejected(String link, ErrorCode errorCode) {
        assertThatThrownBy(() -> resources.downloadMultiByToken(link, IP))
                .isInstanceOfSatisfying(
                        ApiRuntimeException.class, e -> assertThat(e.getCode()).isEqualTo(errorCode));
    }
}
