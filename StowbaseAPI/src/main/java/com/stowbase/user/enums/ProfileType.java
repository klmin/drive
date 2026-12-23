package com.stowbase.user.enums;

import com.stowbase.constants.StowbaseConstants;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.Locale;

@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Getter
public enum ProfileType {
    PROFILE("profiles/");

    private final String basePath;

    public String buildStoragePath(Locale locale, String relativePath) {
        if (locale == null) {
            return basePath + relativePath;
        }
        return basePath + locale.getLanguage() + StowbaseConstants.PATH_SEPARATOR + relativePath;
    }
}