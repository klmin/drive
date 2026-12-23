package com.stowbase.notification.email.util;

import com.stowbase.notification.email.exception.EmailSendException;
import java.time.Duration;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * 발송 한 건 전체의 시간 상한. JavaMail 의 timeout 은 읽기 한 번의 제한이라, 응답을 조금씩 흘리는 서버는 끝없이 붙잡을 수 있다.
 * 가상 스레드에서 보내므로 interrupt 가 막힌 소켓을 닫아 연결까지 정리된다(플랫폼 스레드는 그렇지 않다).
 */
public final class SendTimeLimit {

    private SendTimeLimit() {}

    public static void run(Duration limit, Runnable send) {
        var task = new FutureTask<Void>(send, null);
        Thread.ofVirtual().name("mail-send").start(task);
        try {
            task.get(limit.toMillis(), TimeUnit.MILLISECONDS);
        } catch (ExecutionException e) {
            throw e.getCause() instanceof RuntimeException cause ? cause : new IllegalStateException(e.getCause());
        } catch (TimeoutException e) {
            task.cancel(true);
            throw new EmailSendException("mail send exceeded " + limit, e);
        } catch (InterruptedException e) {
            task.cancel(true);
            Thread.currentThread().interrupt();
            throw new EmailSendException("mail send interrupted", e);
        }
    }
}
