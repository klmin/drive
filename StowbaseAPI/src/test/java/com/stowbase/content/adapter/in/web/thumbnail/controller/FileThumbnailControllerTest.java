package com.stowbase.content.adapter.in.web.thumbnail.controller;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stowbase.abstracts.AbstractMvcTest;
import com.stowbase.common.StowbaseFixtures;
import com.stowbase.content.thumbnail.model.ThumbnailStatus;
import com.stowbase.content.thumbnail.repository.ThumbnailRepository;
import com.stowbase.content.thumbnail.service.ThumbnailStorage;
import com.stowbase.drive.storage.service.StorageService;
import com.stowbase.identity.security.WithMockUserCustom;
import com.stowbase.identity.user.enums.RoleType;
import java.io.ByteArrayInputStream;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.transaction.annotation.Transactional;

/** 썸네일 API — 권한과 상태별 응답. 만들기는 ThumbnailIntegrationTest 가 본다 */
@WithMockUserCustom(userSeq = StowbaseFixtures.ADMIN, roles = "ROLE_USER")
@Transactional
class FileThumbnailControllerTest extends AbstractMvcTest {

    private static final byte[] IMAGE = {1, 2, 3};

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ThumbnailRepository repository;

    @Autowired
    StorageService storageService;

    private final String storageKey = "test/" + UUID.randomUUID();

    @BeforeAll
    static void setUp() {
        initBaseUrl("/api/v1/files");
    }

    @AfterEach
    void cleanUp() {
        storageService.delete(ThumbnailStorage.keyOf(storageKey));
    }

    @Test
    void 만들어진_썸네일은_이미지로_주고_바뀌지_않았으면_304() throws Exception {
        long file = image(StowbaseFixtures.ADMIN);
        ready();

        String etag = mockMvcPerform(withHost(thumbnail(file)))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/jpeg"))
                .andExpect(content().bytes(IMAGE))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-cache, private"))
                .andReturn()
                .getResponse()
                .getHeader(HttpHeaders.ETAG);

        mockMvcPerform(withHost(thumbnail(file).header(HttpHeaders.IF_NONE_MATCH, etag)))
                .andExpect(status().isNotModified());
    }

    @Test
    void 아직_없으면_202_만들_수_없는_형식이면_204() throws Exception {
        long text = StowbaseFixtures.of(jdbc).file(StowbaseFixtures.ADMIN, null, "memo.txt");

        mockMvcPerform(withHost(thumbnail(image(StowbaseFixtures.ADMIN)))).andExpect(status().isAccepted());
        mockMvcPerform(withHost(thumbnail(text))).andExpect(status().isNoContent());
    }

    @Test
    void 보기_공유를_받은_파일은_볼_수_있다() throws Exception {
        var fixtures = StowbaseFixtures.of(jdbc);
        int owner = fixtures.user(StowbaseFixtures.DEFAULT_TENANT, RoleType.USER, "owner");
        long file = image(owner);
        ready();
        fixtures.shareWith(owner, file, StowbaseFixtures.ADMIN, StowbaseFixtures.Perm.VIEW);

        mockMvcPerform(withHost(thumbnail(file).param("ss", String.valueOf(owner))))
                .andExpect(status().isOk());
    }

    @Test
    void 공유받지_않은_남의_파일은_만들어져_있어도_거부한다() throws Exception {
        int owner = StowbaseFixtures.of(jdbc).user(StowbaseFixtures.DEFAULT_TENANT, RoleType.USER, "owner");
        long file = image(owner);
        ready();

        mockMvcPerform(withHost(thumbnail(file).param("ss", String.valueOf(owner))))
                .andExpect(status().isForbidden());
    }

    private static MockHttpServletRequestBuilder thumbnail(long file) {
        return MockMvcRequestBuilders.get("/api/v1/files/{seq}/thumbnail", file);
    }

    private long image(int owner) {
        long file = StowbaseFixtures.of(jdbc).file(owner, null, "photo.png");
        jdbc.update(
                "UPDATE tb_resource SET resource_save_name = ?, ext = 'png' WHERE user_seq = ? AND resource_seq = ?",
                storageKey,
                owner,
                file);
        return file;
    }

    private void ready() {
        repository.claim(storageKey, Instant.now(), Instant.now());
        repository.complete(storageKey, ThumbnailStatus.READY, null, Instant.now());
        storageService.putObject(
                ThumbnailStorage.keyOf(storageKey), "image/jpeg", new ByteArrayInputStream(IMAGE), IMAGE.length);
    }
}
