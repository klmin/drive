package com.stowbase.drive.adapter.in.web.admin.systemconfig.controller;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stowbase.abstracts.AbstractMvcTest;
import com.stowbase.common.response.ApiResponse;
import com.stowbase.drive.adapter.in.web.admin.systemconfig.request.FileSizeLimitUpdateRequest;
import com.stowbase.drive.adapter.in.web.admin.systemconfig.response.FileSizeLimitResponse;
import com.stowbase.drive.adapter.in.web.admin.systemconfig.response.ShareExistsResponse;
import com.stowbase.drive.adapter.in.web.admin.systemconfig.response.StorageResponse;
import com.stowbase.identity.security.WithMockUserCustom;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;

@WithMockUserCustom // (tenantSeq = 3)
@Transactional
class DriveSystemConfigControllerTest extends AbstractMvcTest {

    @BeforeAll
    static void setUp() {
        initBaseUrl("/api/v1/admins/system-config");
    }

    @Test
    void getStorageInfo() {

        ApiResponse<StorageResponse> response =
                getForObject("storage", null, new TypeReference<>() {}, status().isOk());

        Assertions.assertNotNull(response.getData());
        Assertions.assertEquals(OK.value(), response.getCode());
    }

    @Test
    void getFileSizeLimit() {
        ApiResponse<FileSizeLimitResponse> response =
                getForObject("file-size-limit", null, new TypeReference<>() {}, status().isOk());
        Assertions.assertNotNull(response);
        Assertions.assertEquals(OK.value(), response.getCode());
    }

    // @Transactional
    @Test
    void putFileSizeLimit() {
        var request = new FileSizeLimitUpdateRequest(10737418237L);
        ApiResponse<Void> response =
                putForObject("file-size-limit", request, new TypeReference<>() {}, status().isOk());
        Assertions.assertEquals(OK.value(), response.getCode());
    }

    @Transactional
    @Test
    void putFileSizeLimit_null이면_제한없음() {
        var request = new FileSizeLimitUpdateRequest(null);
        ApiResponse<Void> response =
                putForObject("file-size-limit", request, new TypeReference<>() {}, status().isOk());
        Assertions.assertEquals(OK.value(), response.getCode());
    }

    @Test
    void putFileSizeLimit_음수이면_400() {
        var request = new FileSizeLimitUpdateRequest(-1L);
        putForObject("file-size-limit", request, new TypeReference<>() {}, status().isBadRequest());
    }

    @Test
    void putFileSizeLimit_0이면_400() {
        var request = new FileSizeLimitUpdateRequest(0L);
        putForObject("file-size-limit", request, new TypeReference<>() {}, status().isBadRequest());
    }

    @Test
    void getShareExists() {
        ApiResponse<ShareExistsResponse> response =
                getForObject("shares/exists", null, new TypeReference<>() {}, status().isOk());
        Assertions.assertNotNull(response);
        Assertions.assertEquals(OK.value(), response.getCode());
        Assertions.assertNotNull(response.getData());
    }
}
