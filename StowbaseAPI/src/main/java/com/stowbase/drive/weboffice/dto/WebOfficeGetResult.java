package com.stowbase.drive.weboffice.dto;

import java.io.InputStream;
import lombok.Builder;
import lombok.Getter;

@Builder
@Getter
public class WebOfficeGetResult {
    private InputStream inputStream;
}
