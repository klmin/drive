package com.stowbase.identity.adapter.in.web.config.controller;

import com.stowbase.common.annotation.AnonymousAccessible;
import com.stowbase.common.response.ApiResponse;
import com.stowbase.identity.adapter.in.web.config.response.TenantConfigResponse;
import com.stowbase.identity.adapter.in.web.config.usecase.TenantConfigUseCase;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RequiredArgsConstructor
@RestController
@RequestMapping("/api/v1/config")
@Tag(name = "Client configuration")
public class TenantConfigController {

    private final TenantConfigUseCase tenantConfigUseCase;

    /** 화면 전용(외부 API 아님) — 외부 API 호출자(프로비저닝 서버)는 생성 시점에 유형·모드를 이미 안다 */
    @Operation(
            summary = "Get tenant type and user mode",
            description = "Returns the requesting tenant's tenantType and userMode. Both are fixed after creation.")
    @AnonymousAccessible
    @GetMapping("/tenant")
    public ResponseEntity<ApiResponse<TenantConfigResponse>> getTenantConfig() {
        return ApiResponse.success(tenantConfigUseCase.getTenantConfig());
    }
}
