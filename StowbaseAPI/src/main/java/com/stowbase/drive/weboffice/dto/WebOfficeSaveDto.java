package com.stowbase.drive.weboffice.dto;

import com.stowbase.drive.weboffice.enums.WebOfficeSaveType;
import com.stowbase.drive.weboffice.enums.WebOfficeType;
import com.stowbase.identity.user.data.UserDetailData;
import java.io.InputStream;
import lombok.Builder;
import lombok.Getter;

@Builder(toBuilder = true)
@Getter
public class WebOfficeSaveDto {

    private WebOfficeType webOfficeType;
    private Long openTimestamp;
    private Integer loginUserSeq;
    private String loginUserName;
    private Integer userSeq;
    private Long resourceSeq;
    private WebOfficeSaveType webOfficeSaveType;
    private Long size;
    private String docId;
    private InputStream inputStream;

    /** 감사 로그 행위자 - 웹오피스는 SecurityContext가 없어 호출부가 조회한 User를 싣는다. */
    private UserDetailData actor;
}
