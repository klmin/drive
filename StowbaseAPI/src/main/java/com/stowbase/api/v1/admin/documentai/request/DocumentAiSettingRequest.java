package com.stowbase.api.v1.admin.documentai.request;

import jakarta.validation.constraints.NotNull;

public record DocumentAiSettingRequest(@NotNull Boolean enabled) {
}
