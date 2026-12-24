package com.stowbase.identity.adapter.in.web.admin.systemconfig.request;

import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import io.swagger.v3.oas.annotations.media.Schema;

public record GeneralUpdateRequest(
        @Schema(
                title = "Stowbase web address",
                description = "Public web address users use to access this Stowbase installation.")
        @JsonSetter(nulls = Nulls.AS_EMPTY)
        String clientDomain) {}
