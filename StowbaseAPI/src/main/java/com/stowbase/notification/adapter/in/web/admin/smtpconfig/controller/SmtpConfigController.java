package com.stowbase.notification.adapter.in.web.admin.smtpconfig.controller;

import com.stowbase.common.config.externalapi.ExternalApi;
import com.stowbase.common.ratelimit.HeavyApiRateLimitGuard;
import com.stowbase.common.response.ApiResponse;
import com.stowbase.identity.security.CustomUserDetails;
import com.stowbase.identity.tenant.policy.TenantFeature;
import com.stowbase.identity.tenant.policy.TenantFeatureRequired;
import com.stowbase.identity.tenant.policy.TenantRestriction;
import com.stowbase.notification.adapter.in.web.admin.smtpconfig.request.SmtpConfigRequest;
import com.stowbase.notification.adapter.in.web.admin.smtpconfig.request.SmtpConfigTestRequest;
import com.stowbase.notification.adapter.in.web.admin.smtpconfig.response.SmtpConfigResponse;
import com.stowbase.notification.smtpconfig.dto.SmtpConfigSaveDto;
import com.stowbase.notification.smtpconfig.service.SmtpConfigService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admins/smtp-config")
@Tag(name = "Admin - Mail")
public class SmtpConfigController {
    private final SmtpConfigService smtpConfigService;
    private final HeavyApiRateLimitGuard heavyApiRateLimitGuard;

    @ExternalApi
    @Operation(
            summary = "Save tenant mail settings",
            description = "Creates or updates the SMTP configuration used to send email for the tenant.")
    @PostMapping
    @TenantFeatureRequired(TenantFeature.MAIL)
    public ResponseEntity<ApiResponse<Void>> save(
            @AuthenticationPrincipal CustomUserDetails userDetails, @Valid @RequestBody SmtpConfigRequest request) {
        smtpConfigService.saveOrUpdateSmtpConfig(userDetails.getUserSeq(), toSaveDto(request));
        return ApiResponse.success();
    }

    @ExternalApi
    @Operation(
            summary = "Test tenant mail settings",
            description = "Tests the saved SMTP configuration identified by smtpConfigSeq.")
    @PostMapping("/test")
    @TenantFeatureRequired(TenantFeature.MAIL)
    public ResponseEntity<ApiResponse<Void>> testSmtpConfig(@Valid @RequestBody SmtpConfigTestRequest request) {
        heavyApiRateLimitGuard.checkSmtpTest();
        smtpConfigService.testSmtpConfig(request.getSmtpConfigSeq());
        return ApiResponse.success();
    }

    @ExternalApi
    @Operation(
            summary = "Get tenant mail settings",
            description =
                    "Returns the current SMTP configuration and whether a password is set. The response does not contain the password.")
    @TenantRestriction(TenantFeature.SMTP_INFO_VIEW)
    @GetMapping
    public ResponseEntity<ApiResponse<SmtpConfigResponse>> find() {
        var result = smtpConfigService.getSmtpConfig();
        SmtpConfigResponse response =
                SmtpConfigResponse.of(result.smtpConfig(), result.hasPassword(), result.hasOauthInfo());
        return ApiResponse.success(response);
    }

    /** 웹 요청 → SMTP 설정 등록·수정 service 입력 */
    private static SmtpConfigSaveDto toSaveDto(SmtpConfigRequest request) {
        return new SmtpConfigSaveDto(
                request.getSmtpConfigSeq(),
                request.getClientName(),
                request.getHost(),
                request.getPort(),
                request.getEncryptionType(),
                request.getAuthType(),
                request.getUsername(),
                request.getEncPwd(),
                request.getOauthInfo(),
                request.getFromAddress(),
                request.getTestReceiverAddress());
    }
}
