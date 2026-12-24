package com.stowbase.identity.adapter.in.web.admin.user.controller;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stowbase.abstracts.AbstractMvcTest;
import com.stowbase.common.page.CursorType;
import com.stowbase.common.page.request.CursorPagingRequest;
import com.stowbase.common.response.ApiResponse;
import com.stowbase.common.util.StringUtil;
import com.stowbase.identity.adapter.in.web.admin.user.request.AdminUserBulkStatusRequest;
import com.stowbase.identity.adapter.in.web.admin.user.request.AdminUserBulkUpsertRequest;
import com.stowbase.identity.adapter.in.web.admin.user.request.AdminUserBulkUpsertRequest.UserItem;
import com.stowbase.identity.adapter.in.web.admin.user.request.AdminUserListRequest;
import com.stowbase.identity.adapter.in.web.admin.user.response.AdminUserBulkStatusResponse;
import com.stowbase.identity.adapter.in.web.admin.user.response.AdminUserBulkUpsertResponse;
import com.stowbase.identity.adapter.in.web.admin.user.response.AdminUserListResponse;
import com.stowbase.identity.adapter.in.web.admin.user.response.AdminUserStorageUsageResponse;
import com.stowbase.identity.security.WithMockUserCustom;
import com.stowbase.identity.security.enums.AuthSource;
import com.stowbase.identity.user.enums.RoleType;
import com.stowbase.identity.user.enums.UserStatus;
import java.util.Collections;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.MultiValueMap;
import tools.jackson.core.type.TypeReference;

@Slf4j
@WithMockUserCustom(authSource = AuthSource.EXTERNAL)
@Transactional
class ExternalAdminUserControllerTest extends AbstractMvcTest {

    @BeforeAll
    static void setUp() {
        initBaseUrl("/api/public/v1/admins/users");
    }

    @Test
    @Disabled("dev DB 고정 데이터 의존(상태 코드 불일치) — StowbaseFixtures 로 옮길 때 다시 켠다")
    void findDisplayableUsersPaginated() {

        Object cv = null;
        Long ci = null;
        CursorType ct = null;
        Integer ps = 10;
        UserStatus s = null;
        String u = null;

        var request = new AdminUserListRequest(s, u, null);
        var cursorPagingRequest = new CursorPagingRequest(cv, ci, ct, ps);

        MultiValueMap<String, String> params = multiValueMap(request, cursorPagingRequest);

        ApiResponse<List<AdminUserListResponse>> response =
                getForObjectWithMultiParams(null, params, new TypeReference<>() {}, status().isOk());
        assertTrue(response.isResult());
        assertEquals(OK.value(), response.getCode());
        assertEquals(OK.getReasonPhrase(), response.getMessage());
    }

    @Test
    @Disabled("dev DB 고정 데이터 의존(USER_005) — StowbaseFixtures 로 옮길 때 다시 켠다")
    void storageUsage() {

        Integer userSeq = 721;
        String url = StringUtil.buildUrl(userSeq, "storage-usage");
        ApiResponse<AdminUserStorageUsageResponse> response =
                getForObject(url, null, new TypeReference<>() {}, status().isOk());
        assertTrue(response.isResult());
        assertEquals(OK.value(), response.getCode());
        assertEquals(OK.getReasonPhrase(), response.getMessage());
    }

    @Test
    void findUserStatusByUserIds() {

        var request = new AdminUserBulkStatusRequest(List.of(
                "user1@example.com",
                "testuser1@example.com",
                "test11",
                "freefreethink@example.com",
                "test6000@example.com"));

        String url = StringUtil.buildUrl("bulk-status");
        ApiResponse<List<AdminUserBulkStatusResponse>> response =
                postForObject(url, request, new TypeReference<>() {}, status().isOk());
        assertTrue(response.isResult());
        assertEquals(OK.value(), response.getCode());
    }

    @Test
    void findUserStatusByUserIds_whenUserIdsEmpty_returnsBadRequest() {

        var request = new AdminUserBulkStatusRequest(Collections.emptyList());

        String url = StringUtil.buildUrl("bulk-status");
        ApiResponse<Void> response = postForObject(url, request, new TypeReference<>() {}, status().isBadRequest());
        assertFalse(response.isResult());
    }

    @Test
    // @Transactional
    @Disabled("dev DB 고정 데이터 의존(USER_005) — StowbaseFixtures 로 옮길 때 다시 켠다")
    void deleteUser() {
        Integer userSeq = 722;
        String url = StringUtil.buildUrl(userSeq);
        ApiResponse<Void> response = deleteForObject(url, null, new TypeReference<>() {}, status().isOk());
        assertTrue(response.isResult());
        assertEquals(OK.value(), response.getCode());
    }

    @Test
    @Transactional
    @Disabled("dev DB 고정 데이터 의존(QUOTA_004) — StowbaseFixtures 로 옮길 때 다시 켠다")
    void bulkUpsert_insertOnly() {
        var request = new AdminUserBulkUpsertRequest(List.of(
                new UserItem(
                        null,
                        "testbulk1@test.com",
                        "Test1234!",
                        "테스트1",
                        1073741824L,
                        List.of(RoleType.USER),
                        null,
                        null),
                new UserItem(
                        null,
                        "testbulk2@test.com",
                        "Test1234!",
                        "테스트2",
                        973741824L,
                        List.of(RoleType.USER),
                        null,
                        null),
                new UserItem(
                        null,
                        "testbulk3@test.com",
                        "Test1234!",
                        "테스트3",
                        873741824L,
                        List.of(RoleType.USER),
                        null,
                        null),
                new UserItem(
                        null,
                        "testbulk4@test.com",
                        "Test1234!",
                        "테스트4",
                        773741824L,
                        List.of(RoleType.USER),
                        null,
                        null)));

        String url = StringUtil.buildUrl("bulk");
        ApiResponse<AdminUserBulkUpsertResponse> response =
                postForObject(url, request, new TypeReference<>() {}, status().isOk());
        log.info("external bulkUpsert insertOnly response: {}", response.getData());
        assertTrue(response.isResult());
        assertEquals(CREATED.value(), response.getCode());
    }

    @Test
    @Disabled("dev DB 고정 데이터 의존(USER_005) — StowbaseFixtures 로 옮길 때 다시 켠다")
    void bulkUpsert_updateOnly() {
        var request = new AdminUserBulkUpsertRequest(List.of(
                new UserItem(772, null, null, "수정유저1", 2L, null, "+82", "010-1234-5675"),
                new UserItem(771, null, null, "수정유저2", 3L, null, "82", "01012345676")));

        String url = StringUtil.buildUrl("bulk");
        ApiResponse<AdminUserBulkUpsertResponse> response =
                postForObject(url, request, new TypeReference<>() {}, status().isOk());
        log.info("external bulkUpsert updateOnly response: {}", response.getData());
        assertTrue(response.isResult());
        assertEquals(OK.value(), response.getCode());
    }

    @Test
    @Transactional
    @Disabled("dev DB 고정 데이터 의존(USER_005) — StowbaseFixtures 로 옮길 때 다시 켠다")
    void bulkUpsert_mixed() {
        var request = new AdminUserBulkUpsertRequest(List.of(
                new UserItem(
                        null,
                        "bulkmixed@test.com",
                        "Test1234!",
                        "신규유저",
                        1073741824L,
                        List.of(RoleType.USER),
                        null,
                        null),
                new UserItem(
                        null,
                        "bulkmixed2@test.com",
                        "Test1234!",
                        "신규유저2",
                        1073741824L,
                        List.of(RoleType.USER),
                        "82",
                        "01000190029"),
                new UserItem(
                        null,
                        "bulkmixed3@test.com",
                        "Test1234!",
                        "신규유저3",
                        1073741824L,
                        List.of(RoleType.USER),
                        "82",
                        "01000190030"),
                new UserItem(772, null, null, "수정유저10", 1073741824L, null, "+82", "010-1234-5675"),
                new UserItem(771, null, null, "수정유저20", 1073741824L, null, "82", "01012345676")));

        String url = StringUtil.buildUrl("bulk");
        ApiResponse<AdminUserBulkUpsertResponse> response =
                postForObject(url, request, new TypeReference<>() {}, status().isOk());
        log.info("external bulkUpsert mixed response: {}", response.getData());
        assertTrue(response.isResult());
        assertEquals(OK.value(), response.getCode());
    }

    @Test
    void bulkUpsert_emptyUsers_returnsBadRequest() {
        var request = new AdminUserBulkUpsertRequest(Collections.emptyList());

        String url = StringUtil.buildUrl("bulk");
        ApiResponse<Void> response = postForObject(url, request, new TypeReference<>() {}, status().isBadRequest());
        assertFalse(response.isResult());
    }

    @Test
    void bulkUpsert_insertMissingRequiredField_returnsBadRequest() {
        var request = new AdminUserBulkUpsertRequest(
                List.of(new UserItem(null, null, "Test1234!", "유저", 1073741824L, List.of(RoleType.USER), null, null)));

        String url = StringUtil.buildUrl("bulk");
        ApiResponse<Void> response = postForObject(url, request, new TypeReference<>() {}, status().isBadRequest());
        assertFalse(response.isResult());
    }
}
