package com.stowbase.drive.application.share.command;

import com.stowbase.drive.application.share.validation.ShareValidationRequest;
import com.stowbase.drive.share.enums.ShareType;
import java.util.List;

/**
 * 공유 등록 커맨드 — 웹 ShareSaveRequest(rs/st/cv/...)의 application 등가물.
 * 검증기(ShareWriteValidator)가 요구하는 ShareValidationRequest 계약을 레코드 암묵 접근자
 * (targets()는 공변 반환)로 그대로 충족한다.
 */
public record ShareSaveCommand(
        Long resourceSeq,
        ShareType shareType,
        Boolean canView,
        Boolean canEdit,
        Boolean canDownload,
        Boolean canUpload,
        Boolean canShare,
        List<ShareTargetItemCommand> targets,
        // 고위험 민감정보 파일을 회사 밖으로 공유한다는 확인(PII_001 을 받은 뒤 다시 보낼 때 true)
        Boolean piiAcknowledged)
        implements ShareValidationRequest {}
