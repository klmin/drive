package com.stowbase.identity.adapter.in.web.admin.user.pendingdelete.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stowbase.abstracts.AbstractMvcTest;
import com.stowbase.common.page.CursorType;
import com.stowbase.common.page.request.CursorPagingRequest;
import com.stowbase.common.response.ApiResponse;
import com.stowbase.common.util.StringUtil;
import com.stowbase.identity.adapter.in.web.admin.user.pendingdelete.request.AdminPendingDeletePermanentRequest;
import com.stowbase.identity.adapter.in.web.admin.user.pendingdelete.request.AdminPendingDeleteUserListRequest;
import com.stowbase.identity.adapter.in.web.admin.user.pendingdelete.response.AdminPendingDeleteUserListResponse;
import com.stowbase.identity.security.WithMockUserCustom;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.MultiValueMap;
import tools.jackson.core.type.TypeReference;

@WithMockUserCustom
@Transactional
class AdminPendingDeleteUserControllerTest extends AbstractMvcTest {

    @BeforeAll
    static void setUp() {
        initBaseUrl("/api/v1/admins/users/pending-delete");
    }

    @WithMockUserCustom
    @Test
    void findAllCursorPaginated() {

        // Object cv = null;
        // Long ci = null;
        LocalDate sd = LocalDate.of(2025, 10, 5);
        LocalDate ed = LocalDate.of(2025, 10, 8);
        Object cv = null;
        Long ci = null;
        CursorType ct = null;
        Integer ps = 5;
        var request = new AdminPendingDeleteUserListRequest(sd, ed, null, null);

        var cursorPagingRequest = new CursorPagingRequest(cv, ci, ct, ps);

        MultiValueMap<String, String> params = multiValueMap(request, cursorPagingRequest);

        ApiResponse<List<AdminPendingDeleteUserListResponse>> response =
                getForObjectWithMultiParams(null, params, new TypeReference<>() {}, status().isOk());

        Assertions.assertNotNull(response.getData());
        assertEquals(OK.value(), response.getCode());
        assertEquals(OK.getReasonPhrase(), response.getMessage());
        assertEquals(ps, response.getPageSize());
        Assertions.assertNotNull(response.getHasNext());
    }

    @WithMockUserCustom
    @Test
    @Transactional
    @Disabled("dev DB 고정 데이터 의존(USER_005) — StowbaseFixtures 로 옮길 때 다시 켠다")
    void restore() {

        Integer userSeq = 675;
        String url = StringUtil.buildUrl(userSeq, "restore");

        ApiResponse<Void> response = patchForObject(url, null, new TypeReference<>() {}, status().isOk());
        assertEquals(OK.value(), response.getCode());
        assertEquals(OK.getReasonPhrase(), response.getMessage());
    }

    @Test
    @Transactional
    @Disabled("dev DB 고정 데이터 의존(USER_005) — StowbaseFixtures 로 옮길 때 다시 켠다")
    void permanentDelete() throws InterruptedException {
        List<Integer> ul = List.of(914, 675);
        var request = new AdminPendingDeletePermanentRequest(ul);
        String url = StringUtil.buildUrl("permanent-delete");

        ApiResponse<Void> response = patchForObject(url, request, new TypeReference<>() {}, status().isOk());
        assertEquals(OK.value(), response.getCode());
        assertEquals(OK.getReasonPhrase(), response.getMessage());

        Thread.sleep(3000);
    }
}
