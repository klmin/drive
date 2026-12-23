package com.stowbase.notification.email.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.stowbase.notification.email.exception.EmailSendException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSenderImpl;

class SendTimeLimitTest {

    @Test
    void 응답을_조금씩_흘리는_SMTP_서버도_상한에서_끊고_연결을_닫는다() throws Exception {
        try (var server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            var disconnected = CompletableFuture.runAsync(() -> dripUntilDisconnected(server));
            var sender = new JavaMailSenderImpl();
            sender.setHost(server.getInetAddress().getHostAddress());
            sender.setPort(server.getLocalPort());
            sender.getJavaMailProperties().put("mail.smtp.timeout", "30000");
            sender.getJavaMailProperties().put("mail.smtp.writetimeout", "30000");
            Instant start = Instant.now();

            assertThatThrownBy(() -> SendTimeLimit.run(Duration.ofSeconds(1), () -> sender.send(message())))
                    .isInstanceOf(EmailSendException.class);

            assertThat(Duration.between(start, Instant.now())).isLessThan(Duration.ofSeconds(5));
            disconnected.get(10, TimeUnit.SECONDS);
        }
    }

    @Test
    void 발송_실패는_원래_예외_그대로_나온다() {
        var failure = new EmailSendException("down");

        assertThatThrownBy(() -> SendTimeLimit.run(Duration.ofSeconds(1), () -> {
                    throw failure;
                }))
                .isSameAs(failure);
    }

    /** 인사말을 한 글자씩 끝없이 보낸다 — 읽기 한 번마다 응답이 있어 JavaMail 의 timeout 에 걸리지 않는다 */
    private static void dripUntilDisconnected(ServerSocket server) {
        try (var socket = server.accept()) {
            while (true) {
                socket.getOutputStream().write('2');
                Thread.sleep(50);
            }
        } catch (Exception e) {
            // 상대가 끊었다
        }
    }

    private static SimpleMailMessage message() {
        var message = new SimpleMailMessage();
        message.setFrom("from@example.com");
        message.setTo("to@example.com");
        message.setText("text");
        return message;
    }
}
