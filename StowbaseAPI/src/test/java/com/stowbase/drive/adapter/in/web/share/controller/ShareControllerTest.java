package com.stowbase.drive.adapter.in.web.share.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stowbase.abstracts.AbstractMvcTest;
import com.stowbase.common.response.ApiResponse;
import com.stowbase.common.util.StringUtil;
import com.stowbase.drive.adapter.in.web.share.request.SharePathRequest;
import com.stowbase.drive.adapter.in.web.share.request.ShareSaveRequest;
import com.stowbase.drive.adapter.in.web.share.request.ShareTypesRequest;
import com.stowbase.drive.adapter.in.web.share.request.ShareUpdateRequest;
import com.stowbase.drive.adapter.in.web.share.request.ShareUserSearchRequest;
import com.stowbase.drive.adapter.in.web.share.response.ShareDetailResponse;
import com.stowbase.drive.adapter.in.web.share.response.ShareLinkAccessResponse;
import com.stowbase.drive.adapter.in.web.share.response.ShareTypesResponse;
import com.stowbase.drive.adapter.in.web.share.response.ShareUserListResponse;
import com.stowbase.drive.adapter.in.web.share.response.ShareUserSearchResponse;
import com.stowbase.drive.adapter.in.web.share.target.request.ShareTargetRequestItem;
import com.stowbase.drive.share.enums.ShareType;
import com.stowbase.identity.security.WithMockUserCustom;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;

@Slf4j
@WithMockUserCustom
@Transactional
public class ShareControllerTest extends AbstractMvcTest {

    @BeforeAll
    static void setUp() {
        initBaseUrl("/api/v1/shares");
    }

    @WithMockUserCustom(userSeq = 859, tenantSeq = 1)
    @Test
    @Transactional
    @Disabled("dev DB 고정 데이터 의존(AUTH_009) — StowbaseFixtures 로 옮길 때 다시 켠다")
    void save() throws InterruptedException {
        // setTestHost("test6.stowbase.example.com");
        Long rs = 40103L;
        ShareType st = ShareType.PUBLIC_LINK;
        Boolean cv = true;
        Boolean ce = false;
        Boolean cd = true;
        Boolean cu = false;
        Boolean cs = false;

        List<ShareTargetRequestItem> ts = List.of(
                // new ShareTargetRequestItem(876, true, true, true, false, false, true, true),
                new ShareTargetRequestItem(696, true, true, true, false, true, true),
                new ShareTargetRequestItem(21, true, false, true, false, false, true),
                new ShareTargetRequestItem(675, true, false, true, false, false, true)
                // new ShareTargetRequestItem(22, true, true, true, true, true, true, true),
                // new ShareTargetRequestItem(23, true, true, true, true, true, true, true),
                // new ShareTargetRequestItem(26, true, true, true, true, true, true, true)
                );

        ShareSaveRequest request = new ShareSaveRequest(rs, st, cv, ce, cd, cu, cs, ts, null);
        ApiResponse<Void> response = postForObject(request, new TypeReference<>() {}, status().isCreated());
        assertTrue(response.isResult());
        assertEquals(CREATED.value(), response.getCode());
        assertEquals(CREATED.getReasonPhrase(), response.getMessage());
        Thread.sleep(1000);
    }

    @WithMockUserCustom(userSeq = 859)
    @Test
    @Transactional
    @Disabled("dev DB 고정 데이터 의존(AUTH_009) — StowbaseFixtures 로 옮길 때 다시 켠다")
    void update() throws InterruptedException {
        // setTestHost("test6.stowbase.example.com");
        Long shareSeq = 1116L;
        ShareType st = ShareType.SPECIFIC_USERS;
        Boolean cv = true;
        Boolean ce = true;
        Boolean cd = true;
        Boolean cu = false;
        Boolean cs = false;

        List<ShareTargetRequestItem> ts = List.of(
                // new ShareTargetRequestItem(2, true, true, false, false, false, false, true),
                // new ShareTargetRequestItem(21, true, true, false, false, false, false, true),
                new ShareTargetRequestItem(914, true, true, true, true, true, true));

        ShareUpdateRequest request = new ShareUpdateRequest(st, cv, ce, cd, cu, cs, ts, null);
        ApiResponse<Void> response =
                patchForObject(shareSeq.toString(), request, new TypeReference<>() {}, status().isOk());

        assertTrue(response.isResult());
        assertEquals(OK.value(), response.getCode());
        assertEquals(OK.getReasonPhrase(), response.getMessage());

        Thread.sleep(1000);
    }

    @WithMockUserCustom(userSeq = 21, tenantSeq = 1)
    @Test
    @Disabled("dev DB 고정 데이터 의존(AUTH_009) — StowbaseFixtures 로 옮길 때 다시 켠다")
    void detail() {

        Long shareSeq = 1116L;
        Integer ss = 859;
        var url = StringUtil.buildUrl(shareSeq);
        var request = new SharePathRequest(null, ss);

        ApiResponse<ShareDetailResponse> response =
                getForObject(url, request, new TypeReference<>() {}, status().isOk());

        Assertions.assertNotNull(response.getData());
        assertEquals(OK.value(), response.getCode());
        assertEquals(OK.getReasonPhrase(), response.getMessage());
    }

    @WithMockUserCustom(userSeq = 859)
    @Test
    @Transactional
    @Disabled("dev DB 고정 데이터 의존(AUTH_009) — StowbaseFixtures 로 옮길 때 다시 켠다")
    void delete() {
        // setTestHost("test5.stowbase.example.com");
        Long shareSeq = 1110L;

        ApiResponse<ShareDetailResponse> response =
                deleteForObject(shareSeq.toString(), null, new TypeReference<>() {}, status().isOk());

        assertEquals(OK.value(), response.getCode());
        assertEquals(OK.getReasonPhrase(), response.getMessage());
    }

    @WithMockUserCustom(userSeq = 21, tenantSeq = 1)
    @Test
    @Disabled("dev DB 고정 데이터 의존(AUTH_009) — StowbaseFixtures 로 옮길 때 다시 켠다")
    void searchUsers() {
        // setTestHost("test6.stowbase.example.com");
        String searchKeyword = "example.com";
        //        Long shareSeq = 36L;
        Long shareSeq = 1116L;
        Integer ss = 859;
        ShareUserSearchRequest request = new ShareUserSearchRequest(searchKeyword, shareSeq, ss);
        String url = StringUtil.buildUrl("/users/search");

        ApiResponse<ShareUserSearchResponse> response =
                getForObject(url, request, new TypeReference<>() {}, status().isOk());
        Assertions.assertEquals(OK.value(), response.getCode());
        Assertions.assertEquals(OK.getReasonPhrase(), response.getMessage());
    }

    @WithMockUserCustom(userSeq = 21, tenantSeq = 1)
    @Test
    @Disabled("dev DB 고정 데이터 의존(AUTH_009) — StowbaseFixtures 로 옮길 때 다시 켠다")
    void findShareUsers() {

        // setTestHost("test6.stowbase.example.com");
        Long shareSeq = 1116L;
        Integer ss = 859;
        String url = StringUtil.buildUrl(shareSeq, "users");

        Map<String, Object> map = new HashMap<>();
        map.put("ss", ss);

        ApiResponse<List<ShareUserListResponse>> response =
                getForObject(url, map, new TypeReference<>() {}, status().isOk());

        Assertions.assertNotNull(response.getData());
        assertEquals(OK.value(), response.getCode());
        assertEquals(OK.getReasonPhrase(), response.getMessage());
    }

    @WithMockUserCustom(userSeq = 21, tenantSeq = 1)
    // @WithAnonymousUser
    @Test
    @Disabled("dev DB 고정 데이터 의존(SHARE_007) — StowbaseFixtures 로 옮길 때 다시 켠다")
    void accessLink_loggedIn() {
        // setTestHost("test6.stowbase.example.com");
        String token = "XGBYGrv8OeTJeKM7";
        String url = StringUtil.buildUrl("link", token);

        ApiResponse<ShareLinkAccessResponse> response =
                getForObject(url, null, new TypeReference<>() {}, status().isOk());

        Assertions.assertNotNull(response.getData());
        Assertions.assertNotNull(response.getData().isPublicLink());
        assertEquals(OK.value(), response.getCode());
        assertEquals(OK.getReasonPhrase(), response.getMessage());
    }

    @org.springframework.security.test.context.support.WithAnonymousUser
    @Test
    @Disabled("dev DB 고정 데이터 의존(SHARE_007) — StowbaseFixtures 로 옮길 때 다시 켠다")
    void accessLink_notLoggedIn() {
        setTestHost("test6.stowbase.example.com");
        String token = "Pax9kAckCDYdJxYv";
        String url = StringUtil.buildUrl("link", token);

        ApiResponse<ShareLinkAccessResponse> response =
                getForObject(url, null, new TypeReference<>() {}, status().isOk());

        Assertions.assertNotNull(response.getData());
        Assertions.assertNotNull(response.getData().isPublicLink());
        assertEquals(OK.value(), response.getCode());
        assertEquals(OK.getReasonPhrase(), response.getMessage());
    }

    @WithMockUserCustom(userSeq = 902, tenantSeq = 1)
    @Test
    @Disabled("dev DB 고정 데이터 의존(AUTH_009) — StowbaseFixtures 로 옮길 때 다시 켠다")
    void availableShareTypes() {
        // setTestHost("test6.stowbase.example.com");
        Long resourceSeq = 40060L;
        Integer ss = null;
        String url = StringUtil.buildUrl(resourceSeq, "share-types");
        ShareTypesRequest shareTypesRequest = new ShareTypesRequest(resourceSeq, ss);

        ApiResponse<ShareTypesResponse> response =
                getForObject(url, shareTypesRequest, new TypeReference<>() {}, status().isOk());

        Assertions.assertNotNull(response.getData());
        assertEquals(OK.value(), response.getCode());
        assertEquals(OK.getReasonPhrase(), response.getMessage());
    }
}
