package com.stowbase.drive.storage.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;

import com.stowbase.common.file.model.AbortableContent;
import java.io.ByteArrayInputStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.http.AbortableInputStream;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;

@DisplayName("S3ObjectContent — 다운로드가 끊을 수 있는 S3 본문")
class S3ObjectContentTest {

    @Test
    @DisplayName("본문을 그대로 읽는다")
    void readsBody() throws Exception {
        var response = new ResponseInputStream<>(
                GetObjectResponse.builder().build(),
                AbortableInputStream.create(new ByteArrayInputStream(new byte[] {1, 2, 3})));

        try (var content = new S3ObjectContent(response)) {
            assertThat(content.readAllBytes()).containsExactly(1, 2, 3);
        }
    }

    @Test
    @DisplayName("abort·close 를 S3 응답에 전달한다 — 끊긴 다운로드가 남은 본문을 끝까지 읽지 않게")
    void delegatesAbortAndClose() throws Exception {
        ResponseInputStream<?> response = mock(ResponseInputStream.class);
        AbortableContent content = new S3ObjectContent(response);

        content.abort();
        ((S3ObjectContent) content).close();

        InOrder order = inOrder(response);
        order.verify(response).abort();
        order.verify(response).close();
    }
}
