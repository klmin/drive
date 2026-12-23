package com.stowbase.weboffice.service;

import com.stowbase.weboffice.dto.WebOfficeGetDto;
import com.stowbase.weboffice.dto.WebOfficeGetResult;
import com.stowbase.weboffice.dto.WebOfficeInfoDto;
import com.stowbase.weboffice.dto.WebOfficeInfoResult;
import com.stowbase.weboffice.dto.WebOfficeSaveDto;
import com.stowbase.weboffice.dto.WebOfficeSaveResult;

public interface WebOfficeService {

    WebOfficeInfoResult fetchInfo(WebOfficeInfoDto dto);

    WebOfficeGetResult loadFile(WebOfficeGetDto dto);

    WebOfficeSaveResult save(WebOfficeSaveDto dto);
}
