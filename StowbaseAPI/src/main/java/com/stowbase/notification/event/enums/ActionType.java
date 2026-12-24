package com.stowbase.notification.event.enums;

import com.stowbase.notification.payload.NotificationPayload;
import com.stowbase.notification.payload.impl.FileUploadPayload;
import com.stowbase.notification.payload.impl.MalwareDetectedPayload;
import com.stowbase.notification.payload.impl.PiiExposedPayload;
import com.stowbase.notification.payload.impl.SharedPayload;
import com.stowbase.notification.payload.impl.StorageExceededPayload;
import com.stowbase.notification.payload.impl.StorageWarningPayload;
import com.stowbase.notification.payload.impl.UnsharedPayload;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public enum ActionType {
    SHARED("공유됨", SharedPayload.class),
    UNSHARED("공유 해제됨", UnsharedPayload.class),
    STORAGE_WARNING("저장 용량", StorageWarningPayload.class),
    STORAGE_EXCEEDED("저장 용량 초과", StorageExceededPayload.class),
    FILE_UPLOAD("공유 폴더 업로드", FileUploadPayload.class),
    MALWARE_DETECTED("악성코드 발견", MalwareDetectedPayload.class),
    PII_EXPOSED("민감정보 외부 공유", PiiExposedPayload.class),
    ;

    private final String description;
    private final Class<? extends NotificationPayload> payloadClass;
}
