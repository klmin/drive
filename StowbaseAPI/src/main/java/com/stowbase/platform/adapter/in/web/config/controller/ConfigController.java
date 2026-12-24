package com.stowbase.platform.adapter.in.web.config.controller;

import com.hancom.weboffice.common.license.exception.LicenseException;
import com.hancom.weboffice.common.license.exception.LicenseValidatorException;
import com.stowbase.common.annotation.AnonymousAccessible;
import com.stowbase.common.config.externalapi.ExternalApi;
import com.stowbase.common.response.ApiResponse;
import com.stowbase.platform.adapter.in.web.config.response.FileSizeLimitResponse;
import com.stowbase.platform.adapter.in.web.config.response.OfficeResponse;
import com.stowbase.platform.adapter.in.web.config.usecase.ConfigUseCase;
import com.stowbase.platform.license.dto.LicenseErrorResponse;
import com.stowbase.platform.license.exception.ResultCode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RequiredArgsConstructor
@RestController
@RequestMapping("/api/v1/config")
@Slf4j
@Tag(name = "Client configuration")
public class ConfigController {

    private final ConfigUseCase configUseCase;

    @ExternalApi
    @Operation(
            summary = "Get the file upload limit",
            description = "Returns the maximum individual file size reported to Stowbase clients for this tenant.")
    @GetMapping("/file-size-limit")
    public ResponseEntity<ApiResponse<FileSizeLimitResponse>> getFileSizeLimit() {
        return ApiResponse.success(configUseCase.getFileSizeLimit());
    }

    @ExternalApi
    @Operation(
            summary = "Get Office client settings",
            description = "Returns the Office connection type and authentication mode used by Stowbase clients.")
    @AnonymousAccessible
    @GetMapping("/office")
    public ResponseEntity<ApiResponse<OfficeResponse>> getOfficeConfig() {
        OfficeResponse response = configUseCase.getOfficeConfig();
        return ApiResponse.success(response);
    }

    /** USER·ADMIN 공용 — 응답은 ApiResponse 로 감싸지 않는다(프론트 차단 판단이 이 형태를 읽음) */
    @ExternalApi
    @Operation(summary = "Get the license status", description = "Returns the license state for the current tenant.")
    @GetMapping("/license-status")
    public ResponseEntity<?> getLicenseStatus() {
        try {
            Map<String, Object> licenseStateMap = configUseCase.getLicenseStatus();
            if (licenseStateMap == null) {
                ResultCode resultCode = ResultCode.LICENSE_FILE_NOT_EXIST;

                return ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(new LicenseErrorResponse(resultCode.getCode(), resultCode.name()));
            }

            return ResponseEntity.ok(licenseStateMap);

        } catch (LicenseValidatorException e) {
            ResultCode resultCode = ResultCode.fromCode(e.getResultCode());

            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(new LicenseErrorResponse(resultCode.getCode(), resultCode.name()));
        } catch (LicenseException e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(new LicenseErrorResponse(ResultCode.LICENSE));
        }
    }
}
