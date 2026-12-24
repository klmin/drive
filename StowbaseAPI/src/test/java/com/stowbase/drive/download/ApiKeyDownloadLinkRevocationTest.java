package com.stowbase.drive.download;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stowbase.abstracts.AbstractMvcTest;
import com.stowbase.common.StowbaseFixtures;
import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.common.security.TenantContext;
import com.stowbase.drive.application.file.FileDownloadUseCase;
import com.stowbase.drive.permission.enums.PermissionErrorCode;
import com.stowbase.identity.apikey.enums.ApiKeyScope;
import com.stowbase.identity.apikey.enums.ApiKeyStatus;
import com.stowbase.identity.apikey.service.ApiKeyService;
import com.stowbase.identity.user.enums.RoleType;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.EnumSet;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.transaction.annotation.Transactional;

@Transactional
@DisplayName("API Key 로 발급한 다운로드 링크 — 키를 못 쓰게 되면 남은 링크로도 받을 수 없다")
class ApiKeyDownloadLinkRevocationTest extends AbstractMvcTest {

    private static final String IP = "203.0.113.7";

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private EntityManager em;

    @Autowired
    private ApiKeyService apiKeyService;

    @Autowired
    private FileDownloadUseCase files;

    private int apiKeySeq;
    private String token;

    @BeforeEach
    void issueLinkWithApiKey() throws Exception {
        var fixtures = StowbaseFixtures.of(jdbc);
        int user = fixtures.user(StowbaseFixtures.DEFAULT_TENANT, RoleType.USER, "키 사용자");
        long file = fixtures.file(user, null, "report.txt");
        String apiKey = fixtures.apiKey(
                StowbaseFixtures.DEFAULT_TENANT, user, RoleType.USER, EnumSet.of(ApiKeyScope.READ, ApiKeyScope.WRITE));
        apiKeySeq = jdbc.queryForObject("SELECT api_key_seq FROM tb_api_key WHERE api_key = ?", Integer.class, apiKey);

        String body = mockMvc.perform(
                        withHost(MockMvcRequestBuilders.get("/api/public/v1/files/{seq}/download-token", file))
                                .header("Authorization", "Bearer " + apiKey))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String linkUrl = objectMapper.readTree(body).at("/data/linkUrl").asString();
        token = linkUrl.substring(linkUrl.indexOf("dt=") + "dt=".length());
        assertThat(token).contains(".");
        TenantContext.set(StowbaseFixtures.DEFAULT_TENANT);
    }

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("키가 유효하면 받을 수 있다")
    void activeKey() {
        assertThatCode(() -> files.downloadByToken(token, IP)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("키를 비활성화하면 거절")
    void deactivatedKey() {
        apiKeyService.updateStatusForSuperAdmin(apiKeySeq, ApiKeyStatus.INACTIVE);

        assertDenied();
    }

    @Test
    @DisplayName("키를 재발급하면 예전 키가 만든 링크는 거절 — 키 번호와 상태는 그대로다")
    void reissuedKey() {
        apiKeyService.reissueForSuperAdmin(apiKeySeq);

        assertDenied();
    }

    @Test
    @DisplayName("키가 만료되면 거절")
    void expiredKey() {
        apiKeyService.updateExpireDateForSuperAdmin(apiKeySeq, Instant.now().minusSeconds(60));

        assertDenied();
    }

    @Test
    @DisplayName("키가 삭제되면 거절")
    void deletedKey() {
        jdbc.update("DELETE FROM tb_api_key WHERE api_key_seq = ?", apiKeySeq);

        assertDenied();
    }

    private void assertDenied() {
        em.flush();
        em.clear();
        assertThatThrownBy(() -> files.downloadByToken(token, IP))
                .isInstanceOfSatisfying(
                        ApiRuntimeException.class,
                        e -> assertThat(e.getCode()).isEqualTo(PermissionErrorCode.ACCESS_DENIED));
    }
}
