package com.stowbase.identity.user.enums;

import com.stowbase.common.constants.StowbaseConstants;
import java.util.Locale;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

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
