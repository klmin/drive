package com.stowbase.audit.adapter.in.web.userlog.controller;

import com.stowbase.audit.adapter.in.web.userlog.response.UserLogListResponse;
import com.stowbase.audit.userlog.service.UserLogFindService;
import com.stowbase.common.config.externalapi.ExternalApi;
import com.stowbase.common.page.request.CursorPagingRequest;
import com.stowbase.common.response.ApiResponse;
import com.stowbase.common.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/users")
@Tag(name = "Account")
public class UserLogController {
    private final UserLogFindService userLogFindService;

    @ExternalApi
    @Operation(summary = "List your activity", description = "Returns a page of the signed-in user's activity records.")
    @GetMapping("/log")
    public ResponseEntity<ApiResponse<List<UserLogListResponse>>> getCurrentUserLogs(
            @ModelAttribute @Valid CursorPagingRequest pagingRequest) {
        // 파라미터로 받지 않는다 — 인터페이스 타입은 요청 값으로 채워질 수 있다(Spring Data 프로젝션)
        int userSeq = CurrentUser.require().getUserSeq();
        var response = userLogFindService.findMyLogs(userSeq, pagingRequest);
        var list = response.getList().stream().map(UserLogListResponse::from).toList();
        return ApiResponse.successWithCursor(list, response.getPage());
    }
}
