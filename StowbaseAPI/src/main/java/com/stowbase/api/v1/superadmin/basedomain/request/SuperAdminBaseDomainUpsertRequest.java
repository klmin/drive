package com.stowbase.api.v1.superadmin.basedomain.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SuperAdminBaseDomainUpsertRequest(

        /** {@code [scheme://]host[:port]} — 예) {@code stowbase.example.com}, {@code https://stowbase.example.com:8443}, {@code 192.168.0.10:8080}(PATH 모드) */
        @NotBlank
        @Size(max = 300)
        String bd
) {
}
