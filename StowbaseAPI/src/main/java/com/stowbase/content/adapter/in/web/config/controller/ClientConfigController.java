package com.stowbase.content.adapter.in.web.config.controller;

import com.stowbase.common.annotation.AnonymousAccessible;
import com.stowbase.common.config.externalapi.ExternalApi;
import com.stowbase.common.response.ApiResponse;
import com.stowbase.content.adapter.in.web.config.response.ClientConfigResponse;
import com.stowbase.content.adapter.in.web.config.usecase.ClientConfigUseCase;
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
public class ClientConfigController {

    private final ClientConfigUseCase clientConfigUseCase;

    @ExternalApi
    @Operation(
            summary = "Get Stowbase client settings",
            description = "Returns the current tenant settings used to initialize the Stowbase client.")
    @AnonymousAccessible
    @GetMapping
    public ResponseEntity<ApiResponse<ClientConfigResponse>> getClientConfig() {
        var response = clientConfigUseCase.getClientConfig();
        return ApiResponse.success(response);
    }
}
