package com.stowbase.content.adapter.in.web.admin.documentai.request;

import jakarta.validation.constraints.NotNull;

public record DocumentAiSettingRequest(@NotNull Boolean enabled) {}
