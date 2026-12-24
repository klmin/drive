package com.stowbase.platform.license.dto;

import com.stowbase.platform.license.exception.ResultCode;
import lombok.Getter;

@Getter
public class LicenseErrorResponse {
    private final int code;
    private final String error;

    public LicenseErrorResponse(ResultCode resultCode) {
        this.code = resultCode.getCode();
        this.error = resultCode.name();
    }

    public LicenseErrorResponse(int code, String error) {
        this.code = code;
        this.error = error;
    }
}
