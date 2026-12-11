package com.thinkfree.drive.download.service;

import com.thinkfree.drive.common.file.model.FileData;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.task.TaskRejectedException;
import software.amazon.awssdk.http.Abortable;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

/**
 * 단일 파일 다운로드의 자리 — 스토리지 스트림(S3 GetObject)을 열기 <b>전에</b> 잡는다.
 *
 * <p>본문은 다운로드 스트림 풀({@code StreamingAsyncConfig})이 흘려보내고, 풀이 차면 제출이 거절돼 503 이 된다.
 * 그런데 단일 파일은 요청 스레드가 GetObject 를 먼저 열어 두므로, 거절될 요청도 S3 연결을 하나씩 잡았다가 끊었다
 * (2026-12-10 동시 200명 측정: S3 사용 중 연결 최대 199). 다운로드가 몰리면 업로드가 S3 연결을 기다리다 503(STORAGE_009)을 받을 수 있다.
 * <ul>
 *   <li>자리 수 = 스트림 풀 최대 스레드 수. 자리가 없으면 스토리지를 부르지 않고 바로 {@link TaskRejectedException}
 *       — 풀 포화와 같은 503 처리기(ApiGlobalExceptionHandler)와 거절 지표({@code drive_download_stream_rejected_total})를 쓴다.</li>
 *   <li>자리는 스트림과 함께 돌려준다: 본문이 다 보내고 닫을 때, 풀 거절로 {@code PendingDownloadStreams} 가 닫을 때, 열다가 실패할 때.</li>
 *   <li>기다리지 않는다({@link Semaphore#tryAcquire()}) — 기다리는 동안에도 요청 스레드를 잡기 때문.</li>
 * </ul>
 * 폴더·여러 파일 zip 은 본문 스레드 안에서 파일을 하나씩 열어 자리 없이도 S3 연결이 풀 스레드 수를 넘지 않는다.
 */
@Slf4j
public class DownloadStreamSlots {

    private final int maxSlots;
    private final Semaphore slots;
    private final Counter rejected;

    public DownloadStreamSlots(int maxSlots, String rejectedMetric, MeterRegistry meterRegistry) {
        this.maxSlots = maxSlots;
        this.slots = new Semaphore(maxSlots);
        this.rejected = meterRegistry.counter(rejectedMetric);
    }

    /** 자리를 잡고 연다. 돌려받은 스트림을 닫으면 자리도 돌아간다(여러 번 닫아도 한 번만) */
    public FileData open(Supplier<FileData> opener) {
        if (!slots.tryAcquire()) {
            rejected.increment();
            log.warn("Download rejected before opening storage stream — all {} download slots busy", maxSlots);
            throw new TaskRejectedException("All download stream slots are busy");
        }
        try {
            FileData fileData = opener.get();
            return new FileData(fileData.contentType(), new SlotReleasingInputStream(fileData.content()), fileData.contentLength());
        } catch (RuntimeException | Error e) {
            slots.release();
            throw e;
        }
    }

    int inUse() {
        return maxSlots - slots.availablePermits();
    }

    /** 원본이 {@link Abortable}(S3 응답)이면 abort 도 넘긴다 — 거절 정리({@code PendingDownloadStreams})가 남은 본문을 읽지 않고 끊게 */
    private final class SlotReleasingInputStream extends FilterInputStream implements Abortable {

        private final AtomicBoolean released = new AtomicBoolean();

        private SlotReleasingInputStream(InputStream in) {
            super(in);
        }

        @Override
        public long transferTo(OutputStream out) throws IOException {
            return in.transferTo(out); // FilterInputStream 기본 구현은 8KB read 반복 — 원본(S3 응답) 구현을 그대로 쓴다
        }

        @Override
        public void abort() {
            if (in instanceof Abortable abortable) {
                abortable.abort();
            }
        }

        @Override
        public void close() throws IOException {
            try {
                super.close();
            } finally {
                if (released.compareAndSet(false, true)) {
                    slots.release();
                }
            }
        }
    }
}
