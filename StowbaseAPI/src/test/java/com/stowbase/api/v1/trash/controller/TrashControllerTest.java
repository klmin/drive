package com.stowbase.api.v1.trash.controller;

import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import com.stowbase.abstracts.AbstractMvcTest;
import com.stowbase.api.page.request.CursorPagingRequest;
import com.stowbase.api.response.ApiResponse;
import com.stowbase.api.v1.starred.response.StarredListResponse;
import com.stowbase.api.v1.trash.request.TrashFileRestoreRequest;
import com.stowbase.api.v1.trash.request.TrashFolderRestoreRequest;
import com.stowbase.api.v1.trash.request.TrashListRequest;
import com.stowbase.common.search.enums.FileType;
import com.stowbase.common.search.enums.SortOrder;
import com.stowbase.config.security.WithMockUserCustom;
import com.stowbase.resource.enums.ResourceType;
import com.stowbase.trash.enums.TrashSortField;
import com.stowbase.util.StringUtil;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WithMockUserCustom
@Transactional
class TrashControllerTest extends AbstractMvcTest {
    
    @BeforeAll
    static void setUp() {
        initBaseUrl("/api/v1/trash");
    }
    
    @WithMockUserCustom(userSeq = 859)
    @Test
    @Disabled("dev DB 고정 데이터 의존(AUTH_009) — StowbaseFixtures 로 옮길 때 다시 켠다")
    void listWithCursor() {

        Integer ps = 5;
        ResourceType rt = null;
        String di = null;
        LocalDate sd = null;
        LocalDate ed = null;
        FileType ft = null;
        TrashSortField sb = TrashSortField.REGISTER;
        SortOrder so = SortOrder.DESC;
        Long ci = null;
        Object cv = null;

        var cursorPagingRequest = new CursorPagingRequest(cv, ci, null, ps);
        var trashListRequest = new TrashListRequest(rt, di, sd, ed, ft, sb, so);

        var params = multiValueMap(trashListRequest, cursorPagingRequest);

        ApiResponse<List<StarredListResponse>> response = getForObjectWithMultiParams(null, params, new TypeReference<>() {}, status().isOk());

        Assertions.assertNotNull(response.getData());
        assertEquals(OK.value(), response.getCode());
        assertEquals(OK.getReasonPhrase(), response.getMessage());
        assertEquals(ps, response.getPageSize());
        Assertions.assertNotNull(response.getHasNext());

    }

    @Test
    @WithMockUserCustom(userSeq = 668)
    @Disabled("dev DB 고정 데이터 의존(AUTH_009) — StowbaseFixtures 로 옮길 때 다시 켠다")
    void restoreFile(){
        Long resourceSeq = 25162L;
        String url = StringUtil.buildUrl("files", resourceSeq, "restore");
        TrashFileRestoreRequest request = new TrashFileRestoreRequest(false);

        ApiResponse<Void> response = patchForObject(url, request, new TypeReference<>(){}, status().isOk());
        assertEquals(OK.value(), response.getCode());
    }

    @Test
    @WithMockUserCustom(userSeq = 1)
    @Disabled("dev DB 고정 데이터 의존(AUTH_009) — StowbaseFixtures 로 옮길 때 다시 켠다")
    void restoreFolder(){
        Long resourceSeq = 22366L;
        String url = StringUtil.buildUrl("folders", resourceSeq, "restore");
        TrashFolderRestoreRequest request = new TrashFolderRestoreRequest(false);

        ApiResponse<Void> response = patchForObject(url, request, new TypeReference<>(){}, status().isOk());
        assertEquals(OK.value(), response.getCode());
    }

    @Test
    @WithMockUserCustom(userSeq = 859)
    //@Transactional
    @Disabled("dev DB 고정 데이터 의존(AUTH_009) — StowbaseFixtures 로 옮길 때 다시 켠다")
    void deleteFile() throws InterruptedException {
        Long resourceSeq = 40052L;
        String url = StringUtil.buildUrl("files", resourceSeq);

        ApiResponse<Void> response = deleteForObject(url, null, new TypeReference<>(){}, status().isOk());
        assertEquals(OK.value(), response.getCode());
        
        Thread.sleep(5000);
        
    }
    
    @Test
    //@Transactional
    @WithMockUserCustom(userSeq = 1)
    @Disabled("dev DB 고정 데이터 의존(AUTH_009) — StowbaseFixtures 로 옮길 때 다시 켠다")
    void deleteFolder() throws InterruptedException {
        Long resourceSeq = 23776L;
        String url = StringUtil.buildUrl("folders", resourceSeq);

        ApiResponse<Void> response = deleteForObject(url, null, new TypeReference<>(){}, status().isOk());
        assertEquals(OK.value(), response.getCode());
        
        Thread.sleep(5000);
    }
}