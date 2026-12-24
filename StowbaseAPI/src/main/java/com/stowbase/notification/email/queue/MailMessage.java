package com.stowbase.notification.email.queue;

import com.stowbase.notification.resource.NotificationResourceType;
import java.util.Locale;

/**
 * 대기열에 넣는 메일 — 수신자 한 명에 하나(재시도가 이미 받은 사람에게 다시 가지 않게).
 * 초기 비밀번호·재설정 토큰이 들어 있어 toString 에 값을 드러내지 않는다.
 */
public sealed interface MailMessage {

    int tenantSeq();

    Locale locale();

    String toEmail();

    record ShareTargetAdded(
            int tenantSeq,
            Locale locale,
            String toEmail,
            String requestUserId,
            String requestUserName,
            NotificationResourceType resourceType,
            String resourceName)
            implements MailMessage {}

    record PasswordReset(
            int tenantSeq, Locale locale, String toEmail, String userName, String serviceName, String token)
            implements MailMessage {

        @Override
        public String toString() {
            return "PasswordReset[tenantSeq=" + tenantSeq + "]";
        }
    }

    record UserRegistered(int tenantSeq, Locale locale, String toEmail, String serviceName, String password)
            implements MailMessage {

        @Override
        public String toString() {
            return "UserRegistered[tenantSeq=" + tenantSeq + "]";
        }
    }
}
