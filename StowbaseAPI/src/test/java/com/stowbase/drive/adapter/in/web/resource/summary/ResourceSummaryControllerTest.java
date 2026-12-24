package com.stowbase.drive.adapter.in.web.resource.summary;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stowbase.abstracts.AbstractMvcTest;
import com.stowbase.common.StowbaseFixtures;
import com.stowbase.identity.security.WithMockUserCustom;
import com.stowbase.identity.user.enums.RoleType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.transaction.annotation.Transactional;

/**
 * 요약 API 권한 — 보기 권한이 있어야 서비스까지 간다. 기본 테스트 컨텍스트는 문서 AI 가 꺼져 있어(빈 없음)
 * 권한을 통과하면 503(DOCUMENT_AI_001), 통과하지 못하면 그 전에 거부된다. 생성 경로는 DocumentAiPipelineIntegrationTest 가 본다.
 */
@WithMockUserCustom(userSeq = StowbaseFixtures.ADMIN, roles = "ROLE_USER")
@Transactional
class ResourceSummaryControllerTest extends AbstractMvcTest {

    @Autowired
    JdbcTemplate jdbc;

    @BeforeAll
    static void setUp() {
        initBaseUrl("/api/v1/resources");
    }

    @Test
    void 내_파일은_권한을_통과한다() throws Exception {
        long file = StowbaseFixtures.of(jdbc).file(StowbaseFixtures.ADMIN, null, "mine.txt");

        mockMvcPerform(withHost(MockMvcRequestBuilders.get("/api/v1/resources/{seq}/summary", file)))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message").value("서버에 AI 서비스가 설정되어 있지 않습니다."));
    }

    @Test
    void 보기_공유를_받은_파일은_권한을_통과한다() throws Exception {
        var fixtures = StowbaseFixtures.of(jdbc);
        int owner = fixtures.user(StowbaseFixtures.DEFAULT_TENANT, RoleType.USER, "owner");
        long file = fixtures.file(owner, null, "shared.txt");
        fixtures.shareWith(owner, file, StowbaseFixtures.ADMIN, StowbaseFixtures.Perm.VIEW);

        mockMvcPerform(withHost(MockMvcRequestBuilders.post("/api/v1/resources/{seq}/summary", file)
                        .param("ss", String.valueOf(owner))))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void 공유받지_않은_남의_파일은_거부한다() throws Exception {
        var fixtures = StowbaseFixtures.of(jdbc);
        int owner = fixtures.user(StowbaseFixtures.DEFAULT_TENANT, RoleType.USER, "owner");
        long file = fixtures.file(owner, null, "private.txt");

        mockMvcPerform(withHost(MockMvcRequestBuilders.post("/api/v1/resources/{seq}/summary", file)
                        .param("ss", String.valueOf(owner))))
                .andExpect(status().isForbidden());
    }
}
