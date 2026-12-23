package com.stowbase.notification.email.queue;

import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.notification.email.exception.EmailSendException;
import jakarta.mail.MessagingException;
import java.util.Objects;
import java.util.regex.Pattern;
import org.apache.commons.lang3.StringUtils;
import org.springframework.mail.MailException;
import org.springframework.mail.MailSendException;

/**
 * 발송 실패를 남기는 형태 — SMTP 응답 문구에는 수신자 주소나 본문의 링크(재설정 토큰)가 섞일 수 있어 원문은 DB·로그 어디에도 남기지 않는다.
 */
record MailFailure(String reason, boolean permanent) {

    private static final Pattern SMTP_CODE = Pattern.compile("^([245]\\d{2})\\b.*", Pattern.DOTALL);
    private static final int REASON_MAX_LENGTH = 500;

    static MailFailure of(RuntimeException e) {
        if (e instanceof ApiRuntimeException api) {
            return new MailFailure(api.getCode().getErrorCode(), true);
        }
        // 풀 수 없는 내용 — 다시 해도 같다
        return new MailFailure(describe(rootOf(e)), e instanceof IllegalArgumentException);
    }

    /** 예외 종류 + SMTP 응답 코드, 메일 통신이 아닌 오류면 난 자리 */
    private static String describe(Throwable root) {
        String name = root.getClass().getSimpleName();
        if (root instanceof MessagingException) {
            var code = SMTP_CODE.matcher(Objects.requireNonNullElse(root.getMessage(), ""));
            return code.matches() ? name + " " + code.group(1) : name;
        }
        boolean unexpected = root instanceof RuntimeException
                && !(root instanceof EmailSendException || root instanceof MailException);
        return unexpected && root.getStackTrace().length > 0
                ? StringUtils.truncate(name + " at " + root.getStackTrace()[0], REASON_MAX_LENGTH)
                : name;
    }

    /** JavaMailSender 는 메시지별 실패를 cause 가 아니라 따로 싣는다 */
    private static Throwable rootOf(Throwable e) {
        Throwable next = e instanceof MailSendException send && send.getMessageExceptions().length > 0
                ? send.getMessageExceptions()[0]
                : e.getCause();
        return next == null || next == e ? e : rootOf(next);
    }
}
