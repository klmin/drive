package com.stowbase.weboffice.service;

import com.stowbase.weboffice.dto.*;

public interface WebOfficeService {
    
    WebOfficeInfoResult fetchInfo(WebOfficeInfoDto dto);
    WebOfficeGetResult loadFile(WebOfficeGetDto dto);
    WebOfficeSaveResult save(WebOfficeSaveDto dto);
}
