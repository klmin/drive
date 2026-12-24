package com.stowbase.drive.adapter.in.web.recent.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stowbase.abstracts.AbstractMvcTest;
import com.stowbase.common.page.CursorType;
import com.stowbase.common.page.request.CursorPagingRequest;
import com.stowbase.common.response.ApiResponse;
import com.stowbase.drive.adapter.in.web.recent.request.RecentListRequest;
import com.stowbase.drive.adapter.in.web.recent.request.RecentSaveRequest;
import com.stowbase.drive.adapter.in.web.starred.response.StarredListResponse;
import com.stowbase.drive.resource.enums.FileType;
import com.stowbase.drive.resource.enums.ResourceType;
import com.stowbase.identity.security.WithMockUserCustom;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;

@WithMockUserCustom
@Transactional
class RecentControllerTest extends AbstractMvcTest {

    @BeforeAll
    static void setUp() {
        initBaseUrl("/api/v1/recent");
    }

    @Test
    @WithMockUserCustom(userSeq = 859)
    @Disabled("dev DB 고정 데이터 의존(AUTH_009) — StowbaseFixtures 로 옮길 때 다시 켠다")
    void listWithCursor() {

        Integer pi = 1;
        Integer ps = 5;
        ResourceType rt = null;
        String oi = null;
        LocalDate sd = null;
        LocalDate ed = null;
        FileType ft = null;
        Long ci = null;
        Object cv = null;
        CursorType ct = null;

        var cursorPagingRequest = new CursorPagingRequest(cv, ci, ct, ps);
        var request = new RecentListRequest(rt, oi, sd, ed, ft);

        var params = multiValueMap(request, cursorPagingRequest);

        ApiResponse<List<StarredListResponse>> response =
                getForObjectWithMultiParams(null, params, new TypeReference<>() {}, status().isOk());

        Assertions.assertNotNull(response.getData());
        assertEquals(OK.value(), response.getCode());
        assertEquals(OK.getReasonPhrase(), response.getMessage());
        assertEquals(ps, response.getPageSize());
        Assertions.assertNotNull(response.getHasNext());
    }

    @Test
    @WithMockUserCustom(userSeq = 669)
    @Disabled("dev DB 고정 데이터 의존(AUTH_009) — StowbaseFixtures 로 옮길 때 다시 켠다")
    void save() {

        performRecentSave(25149L, 668);
        performRecentSave(25167L, 668);
        performRecentSave(25162L, 668);
        performRecentSave(25154L, 669);
        performRecentSave(25156L, 669);
        performRecentSave(25159L, 670);
        performRecentSave(25195L, 670);
        /*Long rs = null;
        Integer ss = null;

        RecentSaveRequest request = new RecentSaveRequest(rs, ss);
        ApiResponse<Void> response = postForObject(request, new TypeReference<>(){}, status().isOk());
        assertTrue(response.isResult());
        assertEquals(OK.value(), response.getCode());
        assertEquals(OK.getReasonPhrase(), response.getMessage());*/

    }

    private void performRecentSave(Long rs, Integer ss) {
        RecentSaveRequest request = new RecentSaveRequest(rs, ss);
        postForObject(request, new TypeReference<>() {}, status().isOk());
    }
}
