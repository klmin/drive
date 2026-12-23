package com.stowbase.weboffice.converter;

import com.stowbase.resource.enums.ResourceType;
import com.stowbase.weboffice.dto.WebOfficeGetResult;
import com.stowbase.weboffice.dto.WebOfficeInfoResult;
import com.stowbase.weboffice.dto.WebOfficeSaveResult;
import java.io.InputStream;
import java.time.Instant;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface WebOfficeConverter {

    WebOfficeInfoResult toInfoResult(
            ResourceType resourceType,
            String resourceName,
            Instant updateDate,
            Boolean read,
            Boolean write,
            Boolean locked,
            String loginUserName,
            long sizeByte,
            String profileImage,
            String cursorColor,
            int currentVersionNumber);

    WebOfficeGetResult toGetResult(InputStream inputStream);

    WebOfficeSaveResult toSaveResult(String docId);
}
