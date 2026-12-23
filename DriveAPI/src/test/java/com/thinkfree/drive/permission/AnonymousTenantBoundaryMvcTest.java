package com.thinkfree.drive.permission;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.thinkfree.drive.abstracts.AbstractMvcTest;
import com.thinkfree.drive.common.DriveFixtures;
import com.thinkfree.drive.common.DriveFixtures.Perm;
import com.thinkfree.drive.config.security.WithMockUserCustom;
import com.thinkfree.drive.share.enums.ShareType;
import com.thinkfree.drive.tenant.cache.HostTenantCache;
import com.thinkfree.drive.user.enums.RoleType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

@Transactional
@WithMockUserCustom(userSeq = DriveFixtures.ANONYMOUS, roles = "ROLE_ANONYMOUS")
@DisplayName("익명 요청 — 전체 공개 항목도 주인의 테넌트 주소에서만 열린다(다른 테넌트의 IP 정책으로 검사받지 못하게)")
class AnonymousTenantBoundaryMvcTest extends AbstractMvcTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private HostTenantCache hostTenantCache;

    private int owner;
    private long file;

    @BeforeEach
    void publicFileOfDefaultTenant() {
        var fixtures = DriveFixtures.of(jdbc, hostTenantCache);
        fixtures.tenantAddresses();
        owner = fixtures.user(DriveFixtures.DEFAULT_TENANT, RoleType.USER, "공개한 사람");
        file = fixtures.file(owner, null, "public.txt");
        fixtures.share(owner, file, ShareType.PUBLIC_LINK, Perm.EDIT);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "/api/v1/resources/%d?ss=%d",
                "/api/v1/files/%d/view?ss=%d",
                "/api/v1/files/%d/download?ss=%d",
                "/api/v1/files/%d/download-token?ss=%d",
            })
    @DisplayName("다른 테넌트 주소면 403")
    void otherTenantAddress(String url) throws Exception {
        changeTestHost();

        expectRejected(get(url.formatted(file, owner)));
    }

    @Test
    @DisplayName("여러 항목 링크 발급도 다른 테넌트 주소면 403")
    void multiLinkOnOtherTenantAddress() throws Exception {
        changeTestHost();

        expectRejected(multiLink());
    }

    @Test
    @DisplayName("주인의 테넌트 주소면 상세를 보고 링크를 발급받는다")
    void ownerTenantAddress() throws Exception {
        setTestHost(DEFAULT_TEST_HOST);

        for (var request : new MockHttpServletRequestBuilder[] {
            get("/api/v1/resources/%d?ss=%d".formatted(file, owner)),
            get("/api/v1/files/%d/download-token?ss=%d".formatted(file, owner)),
            multiLink()
        }) {
            int status = mockMvc.perform(request).andReturn().getResponse().getStatus();
            assertThat(status).isEqualTo(200);
        }
    }

    private MockHttpServletRequestBuilder multiLink() {
        return post("/api/v1/resources/download-token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"rl\":[{\"ss\":%d,\"rs\":%d}]}".formatted(owner, file));
    }

    private void expectRejected(MockHttpServletRequestBuilder request) throws Exception {
        mockMvc.perform(request)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("REQUEST_006"));
    }
}
