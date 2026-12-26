package com.stowbase.content.docai.extract;

import java.time.Duration;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.apache.tika.exception.EncryptedDocumentException;

/**
 * 믿을 수 없는 파일을 푸는 일에 시간 상한을 두고, 실패를 {@link ExtractionException} 으로 바꾼다.
 * 시간 초과는 스레드를 interrupt 한다. 파서가 무시하면 스레드가 끝날 때까지 CPU 를 쓴다.
 */
public final class BoundedParser implements AutoCloseable {

    private final ExecutorService executor;
    private final Duration timeout;

    private BoundedParser(ExecutorService executor, Duration timeout) {
        this.executor = executor;
        this.timeout = timeout;
    }

    static BoundedParser unlimitedThreads(String threadPrefix, Duration timeout) {
        return new BoundedParser(Executors.newThreadPerTaskExecutor(threads(threadPrefix)), timeout);
    }

    /** 시간 초과 뒤에도 멈추지 않는 파서까지 세어 스레드 수를 묶는다 */
    public static BoundedParser fixedThreads(String threadPrefix, int max, Duration timeout) {
        return new BoundedParser(Executors.newFixedThreadPool(max, threads(threadPrefix)), timeout);
    }

    private static ThreadFactory threads(String prefix) {
        return Thread.ofPlatform().name(prefix, 0).daemon(true).factory();
    }

    public <T> T parse(Callable<T> parser) throws ExtractionException {
        Future<T> parsing = executor.submit(parser);
        try {
            return parsing.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            parsing.cancel(true);
            throw new ExtractionException(ExtractionException.Reason.TIMEOUT, "exceeded " + timeout, e);
        } catch (InterruptedException e) {
            parsing.cancel(true);
            Thread.currentThread().interrupt();
            throw new IllegalStateException("extraction interrupted", e);
        } catch (ExecutionException e) {
            throw translate(e.getCause());
        }
    }

    /** 입력이 로컬 파일이라 여기서 나는 예외는 모두 파일 자체 문제다(손상 zip 의 ZipException 같은 IOException 포함) */
    private static ExtractionException translate(Throwable cause) {
        if (cause instanceof EncryptedDocumentException || cause instanceof org.apache.poi.EncryptedDocumentException) {
            return new ExtractionException(ExtractionException.Reason.ENCRYPTED, null, cause);
        }
        // TikaException·SAXException·IOException·파서 내부 RuntimeException(손상 파일에서 흔하다)·Error(StackOverflow 등)
        String message = cause.getMessage();
        return new ExtractionException(
                ExtractionException.Reason.PARSE_ERROR,
                message == null ? cause.getClass().getSimpleName() : abbreviate(message),
                cause);
    }

    private static String abbreviate(String message) {
        return message.length() > 300 ? message.substring(0, 300) : message;
    }

    @Override
    public void close() {
        executor.shutdownNow();
    }
}
