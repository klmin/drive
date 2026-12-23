package com.stowbase.application.apikey.command;

import java.time.Instant;
import lombok.Builder;

@Builder
public record ApiKeyExpireDateUpdateCommand(Integer apiKeySeq, Instant expireDate) {}
