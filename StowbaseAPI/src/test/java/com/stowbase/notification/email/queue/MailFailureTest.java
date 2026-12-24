package com.stowbase.notification.email.queue;

import static org.assertj.core.api.Assertions.assertThat;

import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.notification.email.exception.EmailSendException;
import com.stowbase.notification.smtpconfig.exception.SmtpConfigErrorCode;
import jakarta.mail.MessagingException;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.mail.MailSendException;

class MailFailureTest {

    @Test
    void SMTP_응답은_코드만_남기고_문구의_수신자와_링크는_남기지_않는다() {
        var rejected =
                new MessagingException("554 5.7.1 <to@example.com> blocked https://stowbase/reset-password?t=token");
        var failure =
                MailFailure.of(new EmailSendException("failed", new MailSendException(Map.of(new Object(), rejected))));

        assertThat(failure).isEqualTo(new MailFailure("MessagingException 554", false));
    }

    @Test
    void 설정이_없거나_풀_수_없는_내용은_다시_시도하지_않는다() {
        assertThat(MailFailure.of(ApiRuntimeException.type(SmtpConfigErrorCode.SMTP_CONFIG_NOT_FOUND)))
                .isEqualTo(new MailFailure(SmtpConfigErrorCode.SMTP_CONFIG_NOT_FOUND.getErrorCode(), true));
        assertThat(MailFailure.of(new IllegalArgumentException("payload")).permanent())
                .isTrue();
    }
}
