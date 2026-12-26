package com.stowbase.content.adapter.in.web.compare;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stowbase.abstracts.AbstractMvcTest;
import com.stowbase.common.StowbaseFixtures;
import com.stowbase.identity.security.WithMockUserCustom;
import com.stowbase.identity.user.enums.RoleType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.transaction.annotation.Transactional;

/** 버전 비교 API 권한 — 비교할 수 없는 형식(png)으로 두어 통과하면 스토리지 없이 UNSUPPORTED 로 끝난다 */
@WithMockUserCustom(userSeq = StowbaseFixtures.ADMIN, roles = "ROLE_USER")
@Transactional
class VersionCompareControllerTest extends AbstractMvcTest {

    @Autowired
    JdbcTemplate jdbc;

    StowbaseFixtures fixtures;

    @BeforeAll
    static void setUp() {
        initBaseUrl("/api/v1/resources");
    }

    @BeforeEach
    void fixtures() {
        fixtures = StowbaseFixtures.of(jdbc);
    }

    @Test
    void 내_파일의_버전을_비교한다() throws Exception {
        long file = file(StowbaseFixtures.ADMIN, "mine.png");

        compare(file, version(StowbaseFixtures.ADMIN, file), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("UNSUPPORTED"))
                .andExpect(jsonPath("$.data.changes").isEmpty());
    }

    @Test
    void 다운로드_권한을_받은_파일은_비교한다() throws Exception {
        int owner = fixtures.user(StowbaseFixtures.DEFAULT_TENANT, RoleType.USER, "owner");
        long file = file(owner, "shared.png");
        var download = new StowbaseFixtures.Perm(true, false, true, false, false, false);
        fixtures.shareWith(owner, file, StowbaseFixtures.ADMIN, download);

        compare(file, version(owner, file), owner).andExpect(status().isOk());
    }

    @Test
    void 보기_권한만으로는_이전_버전의_내용을_볼_수_없다() throws Exception {
        int owner = fixtures.user(StowbaseFixtures.DEFAULT_TENANT, RoleType.USER, "owner");
        long file = file(owner, "shared.png");
        fixtures.shareWith(owner, file, StowbaseFixtures.ADMIN, StowbaseFixtures.Perm.VIEW);

        compare(file, version(owner, file), owner).andExpect(status().isForbidden());
    }

    /** 권한을 통과하면 테스트 서버에 AI 가 없어 503 으로 끝난다 */
    @Test
    void 요약도_다운로드_권한이_있어야_한다() throws Exception {
        int owner = fixtures.user(StowbaseFixtures.DEFAULT_TENANT, RoleType.USER, "owner");
        var download = new StowbaseFixtures.Perm(true, false, true, false, false, false);
        long viewable = file(owner, "view.png");
        fixtures.shareWith(owner, viewable, StowbaseFixtures.ADMIN, StowbaseFixtures.Perm.VIEW);
        long downloadable = file(owner, "download.png");
        fixtures.shareWith(owner, downloadable, StowbaseFixtures.ADMIN, download);
        long hidden = file(owner, "private.png");

        summarize(viewable, version(owner, viewable), owner).andExpect(status().isForbidden());
        summarize(hidden, version(owner, hidden), owner).andExpect(status().isForbidden());
        summarize(downloadable, version(owner, downloadable), owner).andExpect(status().isServiceUnavailable());
    }

    private ResultActions summarize(long file, long from, int owner) throws Exception {
        return mockMvcPerform(
                withHost(MockMvcRequestBuilders.post("/api/v1/resources/{seq}/versions/compare/summary", file)
                        .param("from", String.valueOf(from))
                        .param("ss", String.valueOf(owner))));
    }

    @Test
    void 공유받지_않은_남의_파일은_거부한다() throws Exception {
        int owner = fixtures.user(StowbaseFixtures.DEFAULT_TENANT, RoleType.USER, "owner");
        long file = file(owner, "private.png");

        compare(file, version(owner, file), owner).andExpect(status().isForbidden());
    }

    @Test
    void 다른_파일의_버전은_찾지_못한다() throws Exception {
        long mine = file(StowbaseFixtures.ADMIN, "mine.png");
        int owner = fixtures.user(StowbaseFixtures.DEFAULT_TENANT, RoleType.USER, "owner");
        long others = file(owner, "private.png");
        long another = file(StowbaseFixtures.ADMIN, "another.png");

        long othersVersion = version(owner, others);
        compare(mine, othersVersion, null).andExpect(status().isNotFound());
        compare(mine, version(StowbaseFixtures.ADMIN, another), null).andExpect(status().isNotFound());
        mockMvcPerform(withHost(MockMvcRequestBuilders.get("/api/v1/resources/{seq}/versions/compare", mine)
                        .param("from", String.valueOf(version(StowbaseFixtures.ADMIN, mine)))
                        .param("to", String.valueOf(othersVersion))))
                .andExpect(status().isNotFound());
    }

    @Test
    void 앞_버전을_주지_않으면_잘못된_요청이다() throws Exception {
        long file = file(StowbaseFixtures.ADMIN, "mine.png");

        mockMvcPerform(withHost(MockMvcRequestBuilders.get("/api/v1/resources/{seq}/versions/compare", file)))
                .andExpect(status().isBadRequest());
    }

    private ResultActions compare(long file, long from, Integer owner) throws Exception {
        var request = MockMvcRequestBuilders.get("/api/v1/resources/{seq}/versions/compare", file)
                .param("from", String.valueOf(from));
        if (owner != null) {
            request.param("ss", String.valueOf(owner));
        }
        return mockMvcPerform(withHost(request));
    }

    private long file(int owner, String name) {
        long file = fixtures.file(owner, null, name);
        jdbc.update(
                "UPDATE tb_resource SET resource_save_name = ? WHERE user_seq = ? AND resource_seq = ?",
                "compare/" + file,
                owner,
                file);
        return file;
    }

    private long version(int owner, long file) {
        return jdbc.queryForObject(
                "INSERT INTO tb_resource_version (user_seq, resource_seq, owner_seq, resource_save_name, version_number, size_byte, status, register_user_seq)"
                        + " VALUES (?, ?, ?, ?, 1, 3, 'SUCCESS', ?) RETURNING resource_version_seq",
                Long.class,
                owner,
                file,
                owner,
                "compare/" + file + "/v1",
                owner);
    }
}
