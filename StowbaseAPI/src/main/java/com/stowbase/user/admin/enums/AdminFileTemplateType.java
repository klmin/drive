package com.stowbase.user.admin.enums;

import com.stowbase.constants.StowbaseConstants;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;


@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Getter
public enum AdminFileTemplateType {
    USER_IMPORT_CSV("admin-users-import_sample.csv")
    ;

    private static final String BASE_PATH = "admin/template";
    
    private final String fileName;
    
    public String getClasspath() {
        return BASE_PATH + StowbaseConstants.PATH_SEPARATOR + fileName;
    }
   
}
