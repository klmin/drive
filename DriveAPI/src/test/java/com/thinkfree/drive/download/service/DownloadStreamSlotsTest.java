package com.thinkfree.drive.download.service;

import com.thinkfree.drive.common.file.model.FileData;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.task.TaskRejectedException;
import software.amazon.awssdk.http.Abortable;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("DownloadStreamSlots — 스토리지 스트림을 열기 전에 자리를 잡는다")
class DownloadStreamSlotsTest {

    private static final String METRIC = "test.download.rejected";

    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    private final DownloadStreamSlots slots = new DownloadStreamSlots(2, METRIC, registry);

    @Test
    @DisplayName("자리가 없으면 스토리지를 부르지 않고 거절(503 처리기와 같은 TaskRejectedException)·지표 증가")
    void rejectsBeforeOpeningWhenFull() throws Exception {
        slots.open(() -> data(new byte[]{1}));
        slots.open(() -> data(new byte[]{2}));
        AtomicInteger opened = new AtomicInteger();

        assertThatThrownBy(() -> slots.open(() -> {
            opened.incrementAndGet();
            return data(new byte[0]);
        })).isInstanceOf(TaskRejectedException.class);

        assertThat(opened).hasValue(0);
        assertThat(registry.counter(METRIC).count()).isEqualTo(1);
    }

    @Test
    @DisplayName("스트림을 닫으면 자리가 돌아간다 — 여러 번 닫아도 한 번만")
    void closeReleasesOnce() throws Exception {
        FileData first = slots.open(() -> data(new byte[]{1, 2, 3}));
        slots.open(() -> data(new byte[0]));

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (InputStream in = first.content()) {
            in.transferTo(out);
        }
        first.content().close();

        assertThat(out.toByteArray()).containsExactly(1, 2, 3);
        assertThat(slots.inUse()).isEqualTo(1);
    }

    @Test
    @DisplayName("열다가 실패하면 자리를 돌려준다")
    void releasesWhenOpenFails() {
        assertThatThrownBy(() -> slots.open(() -> {
            throw new IllegalStateException("storage down");
        })).isInstanceOf(IllegalStateException.class);

        assertThat(slots.inUse()).isZero();
    }

    @Test
    @DisplayName("원본이 Abortable(S3 응답)이면 abort 를 넘긴다 — 거절 정리가 남은 본문을 읽지 않게")
    void delegatesAbort() {
        AbortableStream original = new AbortableStream();
        FileData fileData = slots.open(() -> new FileData("application/octet-stream", original, 0));

        assertThat(fileData.content()).isInstanceOf(Abortable.class);
        ((Abortable) fileData.content()).abort();

        assertThat(original.aborted.get()).isTrue();
    }

    private static FileData data(byte[] bytes) {
        return new FileData("application/octet-stream", new ByteArrayInputStream(bytes), bytes.length);
    }

    private static final class AbortableStream extends ByteArrayInputStream implements Abortable {
        private final AtomicBoolean aborted = new AtomicBoolean();

        private AbortableStream() {
            super(new byte[0]);
        }

        @Override
        public void abort() {
            aborted.set(true);
        }
    }
}
