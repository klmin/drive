package com.stowbase.drive.adapter.in.web.starred.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stowbase.abstracts.AbstractMvcTest;
import com.stowbase.common.page.CursorType;
import com.stowbase.common.page.request.CursorPagingRequest;
import com.stowbase.common.page.request.PagingRequest;
import com.stowbase.common.response.ApiResponse;
import com.stowbase.common.search.enums.SortOrder;
import com.stowbase.drive.adapter.in.web.starred.request.StarredListRequest;
import com.stowbase.drive.adapter.in.web.starred.request.StarredSaveRequest;
import com.stowbase.drive.adapter.in.web.starred.response.StarredListResponse;
import com.stowbase.drive.resource.enums.FileType;
import com.stowbase.drive.resource.enums.ResourceType;
import com.stowbase.drive.starred.enums.StarredSortField;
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
class StarredControllerTest extends AbstractMvcTest {

    @BeforeAll
    static void setUp() {
        initBaseUrl("/api/v1/starred");
    }

    @Test
    @WithMockUserCustom(userSeq = 859)
    @Disabled("dev DB 고정 데이터 의존(AUTH_009) — StowbaseFixtures 로 옮길 때 다시 켠다")
    void list() {

        Integer pi = 1;
        Integer ps = 10;
        ResourceType rt = null;
        String oi = null;
        LocalDate sd = null;
        LocalDate ed = null;
        FileType ft = null;
        StarredSortField sb = StarredSortField.NAME;
        SortOrder so = SortOrder.DESC;

        var pagingRequest = new PagingRequest(pi, ps);
        var request = new StarredListRequest(rt, oi, sd, ed, ft, sb, so);
        var params = multiValueMap(request, pagingRequest);

        ApiResponse<List<StarredListResponse>> response =
                getForObjectWithMultiParams(null, params, new TypeReference<>() {}, status().isOk());

        Assertions.assertNotNull(response.getData());
        assertEquals(OK.value(), response.getCode());
        assertEquals(OK.getReasonPhrase(), response.getMessage());
        assertEquals(ps, response.getPageSize());
    }

    @Test
    @WithMockUserCustom(userSeq = 669)
    @Disabled("dev DB 고정 데이터 의존(AUTH_009) — StowbaseFixtures 로 옮길 때 다시 켠다")
    void listWithCursor() {

        Integer ps = 20;
        ResourceType rt = null;
        String oi = null;
        LocalDate sd = null;
        LocalDate ed = null;
        FileType ft = null;
        StarredSortField sb = null;
        SortOrder so = null;
        Long ci = null;
        Object cv = null;
        CursorType ct = null;

        var cursorPagingRequest = new CursorPagingRequest(cv, ci, ct, ps);
        var request = new StarredListRequest(rt, oi, sd, ed, ft, sb, so);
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
    @WithMockUserCustom(userSeq = 21)
    @Disabled("dev DB 고정 데이터 의존(AUTH_009) — StowbaseFixtures 로 옮길 때 다시 켠다")
    void save() {

        performStarredSave(25251L, 21);
        /*performStarredSave(25167L, 668);
        performStarredSave(25162L, 668);
        performStarredSave(25154L, 669);
        performStarredSave(25156L, 669);
        performStarredSave(25159L, 670);
        performStarredSave(25195L, 670);*/

        //        Long rs = 602L;
        //        Integer ss = 21;
        //
        //        StarredSaveRequest request = new StarredSaveRequest(rs, ss);
        //        ApiResponse<Void> response = postForObject(request, new TypeReference<>(){}, status().isCreated());
        //        assertTrue(response.isResult());
        //        assertEquals(CREATED.value(), response.getCode());
        //        assertEquals(CREATED.getReasonPhrase(), response.getMessage());

    }

    @Test
    @WithMockUserCustom(userSeq = 1)
    @Disabled("dev DB 고정 데이터 의존(AUTH_009) — StowbaseFixtures 로 옮길 때 다시 켠다")
    void delete() {
        Long starredSeq = 92L;
        ApiResponse<Void> response =
                deleteForObject(String.valueOf(starredSeq), null, new TypeReference<>() {}, status().isOk());
        assertTrue(response.isResult());
        assertEquals(OK.value(), response.getCode());
        assertEquals(OK.getReasonPhrase(), response.getMessage());
    }

    private void performStarredSave(Long rs, Integer ss) {
        StarredSaveRequest request = new StarredSaveRequest(rs, ss);
        postForObject(request, new TypeReference<>() {}, status().isCreated());
    }
}
