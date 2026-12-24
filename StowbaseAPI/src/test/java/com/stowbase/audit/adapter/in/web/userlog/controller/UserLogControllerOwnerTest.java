package com.stowbase.audit.adapter.in.web.userlog.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stowbase.audit.userlog.service.UserLogFindService;
import com.stowbase.common.page.CursorApiPage;
import com.stowbase.common.page.response.CursorPaginationResponse;
import com.stowbase.common.security.CurrentUser;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

@DisplayName("내 접속 기록은 요청 값과 상관없이 로그인한 사용자의 것만 조회한다")
class UserLogControllerOwnerTest {

    private static final int ME = 7;

    private final UserLogFindService userLogFindService = mock(UserLogFindService.class);

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("다른 사용자 번호를 파라미터로 보내도 내 번호로 조회한다")
    void ignoresUserSeqParameter() throws Exception {
        CurrentUser me = mock(CurrentUser.class);
        given(me.getUserSeq()).willReturn(ME);
        SecurityContextHolder.getContext()
                .setAuthentication(new UsernamePasswordAuthenticationToken(me, null, List.of()));
        given(userLogFindService.findMyLogs(any(), any()))
                .willReturn(CursorPaginationResponse.of(List.of(), CursorApiPage.of(10, null, null, null, false)));

        MockMvcBuilders.standaloneSetup(new UserLogController(userLogFindService))
                .build()
                .perform(get("/api/v1/users/log").param("ps", "10").param("userSeq", "99"))
                .andExpect(status().isOk());

        then(userLogFindService).should().findMyLogs(eq(ME), any());
    }
}
