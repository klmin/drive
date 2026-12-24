package com.stowbase.drive.storage.service;

import com.stowbase.common.file.model.AbortableContent;
import java.io.FilterInputStream;
import software.amazon.awssdk.core.ResponseInputStream;

/** S3 응답 본문 — 다 읽지 않고 닫으면 SDK 가 남은 본문을 끝까지 읽으므로, 그만 읽을 때는 끊는다 */
class S3ObjectContent extends FilterInputStream implements AbortableContent {

    private final ResponseInputStream<?> response;

    S3ObjectContent(ResponseInputStream<?> response) {
        super(response);
        this.response = response;
    }

    @Override
    public void abort() {
        response.abort();
    }
}
