package com.stowbase.drive.weboffice.service;

import com.stowbase.drive.weboffice.dto.WebOfficeGetDto;
import com.stowbase.drive.weboffice.dto.WebOfficeGetResult;
import com.stowbase.drive.weboffice.dto.WebOfficeInfoDto;
import com.stowbase.drive.weboffice.dto.WebOfficeInfoResult;
import com.stowbase.drive.weboffice.dto.WebOfficeSaveDto;
import com.stowbase.drive.weboffice.dto.WebOfficeSaveResult;

public interface WebOfficeService {

    WebOfficeInfoResult fetchInfo(WebOfficeInfoDto dto);

    WebOfficeGetResult loadFile(WebOfficeGetDto dto);

    WebOfficeSaveResult save(WebOfficeSaveDto dto);
}
