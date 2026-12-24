package com.stowbase.drive.document.enums;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.stowbase.common.constants.StowbaseConstants;
import com.stowbase.common.messagesource.keys.MessageKeys;
import java.util.Locale;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.springframework.context.i18n.LocaleContextHolder;

@AllArgsConstructor(access = AccessLevel.PRIVATE)
public enum DocumentTemplateType {
    PPT(MessageKeys.DOCUMENT_NEW_PPT, "NewDoc.pptx"),
    WORD(MessageKeys.DOCUMENT_NEW_WORD, "NewDoc.docx"),
    EXCEL(MessageKeys.DOCUMENT_NEW_EXCEL, "NewDoc.xlsx"),
    NOTE(MessageKeys.DOCUMENT_NEW_NOTE, "new.tfi");

    private static final String BASE_PATH = "documents/";

    @Getter
    private final String messageKey;

    private final String classpath;

    public String getClasspath() {
        return getClasspath(LocaleContextHolder.getLocale());
    }

    public String getClasspath(Locale locale) {
        return buildLocalizedPath(locale, classpath);
    }

    private String buildLocalizedPath(Locale locale, String relativePath) {
        if (locale == null) {
            return BASE_PATH + relativePath;
        }
        return BASE_PATH + locale.getLanguage() + StowbaseConstants.PATH_SEPARATOR + relativePath;
    }

    @JsonCreator
    public static DocumentTemplateType from(String value) {
        return value == null ? null : valueOf(value.toUpperCase());
    }
}
