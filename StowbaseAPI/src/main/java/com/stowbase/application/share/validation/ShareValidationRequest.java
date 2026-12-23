package com.stowbase.application.share.validation;

import com.stowbase.share.enums.ShareType;
import java.util.List;

public interface ShareValidationRequest {

    ShareType shareType();

    Boolean canView();

    Boolean canEdit();

    Boolean canDownload();

    Boolean canUpload();

    Boolean canShare();

    List<? extends ShareTargetValidationItem> targets();
}
