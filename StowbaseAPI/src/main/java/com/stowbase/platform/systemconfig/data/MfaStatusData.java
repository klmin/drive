package com.stowbase.platform.systemconfig.data;

import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class MfaStatusData {
    private boolean enabled;
}
