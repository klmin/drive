package com.stowbase.platform.adapter.in.web.build.response;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.LocalDateTime;

public record BuildResponse(
        String applicationName,
        String buildFileName,
        String version,
        String profile,
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm") LocalDateTime buildTime) {}
