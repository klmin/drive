package com.stowbase.audit.adapter.in.web.userlog.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stowbase.abstracts.AbstractMvcTest;
import com.stowbase.audit.adapter.in.web.userlog.response.UserLogListResponse;
import com.stowbase.common.page.CursorType;
import com.stowbase.common.page.request.CursorPagingRequest;
import com.stowbase.common.response.ApiResponse;
import com.stowbase.common.util.StringUtil;
import com.stowbase.identity.security.WithMockUserCustom;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.MultiValueMap;
import tools.jackson.core.type.TypeReference;

@Slf4j
@WithMockUserCustom
@Transactional
class UserLogControllerTest extends AbstractMvcTest {

    @BeforeAll
    static void setUp() {
        initBaseUrl("/api/v1/users");
    }

    @Test
    @Disabled("dev DB 고정 데이터 의존(AUTH_009) — StowbaseFixtures 로 옮길 때 다시 켠다")
    void getCurrentUserLogs() {

        Object cv = null;
        Long ci = null;
        CursorType ct = null;
        Integer ps = 10;

        var cursorPagingRequest = new CursorPagingRequest(cv, ci, ct, ps);
        MultiValueMap<String, String> params = multiValueMap(cursorPagingRequest);

        String url = StringUtil.buildUrl("log");
        ApiResponse<List<UserLogListResponse>> response =
                getForObjectWithMultiParams(url, params, new TypeReference<>() {}, status().isOk());

        assertTrue(response.isResult());
        assertEquals(OK.value(), response.getCode());
        assertEquals(OK.getReasonPhrase(), response.getMessage());
    }
}
