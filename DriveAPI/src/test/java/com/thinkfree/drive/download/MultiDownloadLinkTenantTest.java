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
import com.thinkfree.drive.global.exception.GlobalErrorCode;
import com.thinkfree.drive.global.security.TenantContext;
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
@DisplayName("여러 항목 zip 링크 — 파일·폴더 링크처럼 발급받은 사용자의 테넌트 주소로만 열린다")
class MultiDownloadLinkTenantTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private DownloadTokenService tokens;

    @Autowired
    private ResourceDownloadUseCase resources;

    private String token;

    @BeforeEach
    void issueLink() {
        var fixtures = DriveFixtures.of(jdbc);
        int user = fixtures.user(DriveFixtures.DEFAULT_TENANT, RoleType.USER, "링크 주인");
        long file = fixtures.file(user, null, "report.txt");
        token = tokens.createSignedUrlForMulti(
                new LinkedHashSet<>(List.of(new MultiDownloadPayload.DownloadItem(user, file))), user);
    }

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("자기 테넌트 주소면 받을 수 있다")
    void ownTenant() {
        TenantContext.set(DriveFixtures.DEFAULT_TENANT);

        assertThatCode(() -> resources.downloadMultiByToken(token)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("다른 테넌트 주소면 거절")
    void otherTenant() {
        TenantContext.set(DriveFixtures.DEFAULT_TENANT + 1);

        assertThatThrownBy(() -> resources.downloadMultiByToken(token))
                .isInstanceOfSatisfying(
                        ApiRuntimeException.class,
                        e -> assertThat(e.getCode()).isEqualTo(GlobalErrorCode.INVALID_USER));
    }
}
