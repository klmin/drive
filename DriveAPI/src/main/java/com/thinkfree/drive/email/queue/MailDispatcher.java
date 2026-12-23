package com.thinkfree.drive.email.queue;

import com.thinkfree.drive.app.properties.AppFrontProperty;
import com.thinkfree.drive.auth.utils.TokenHasher;
import com.thinkfree.drive.email.dto.ShareTargetAddedEmailDto;
import com.thinkfree.drive.email.dto.UserCsvRegisteredEmailDto;
import com.thinkfree.drive.email.dto.UserPasswordResetEmailDto;
import com.thinkfree.drive.email.service.EmailService;
import com.thinkfree.drive.global.service.ClientDomainService;
import com.thinkfree.drive.user.token.repository.PasswordResetTokenRepository;
import com.thinkfree.drive.util.StringUtil;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 대기열에서 꺼낸 메일을 종류에 맞는 발송으로 넘긴다 */
@Component
@RequiredArgsConstructor
public class MailDispatcher {

    private final EmailService emailService;
    private final ClientDomainService clientDomainService;
    private final AppFrontProperty appFrontProperty;
    private final PasswordResetTokenRepository passwordResetTokenRepository;

    /** 보내도 쓸 수 없는 메일 — 재설정을 다시 요청했거나 이미 바꿔서 토큰이 사라졌다. 늦게 도착한 죽은 링크가 새 메일을 가리지 않게 한다 */
    public boolean isStale(MailMessage message) {
        return message instanceof MailMessage.PasswordReset reset
                && passwordResetTokenRepository.findByTokenHash(TokenHasher.hash(reset.token())) == null;
    }

    public void dispatch(MailMessage message) {
        switch (message) {
            case MailMessage.ShareTargetAdded m -> emailService.sendShareTargetAddedEmail(toDto(m));
            case MailMessage.PasswordReset m -> emailService.sendPasswordResetEmail(toDto(m));
            case MailMessage.UserRegistered m ->
                emailService.sendUserCsvRegisteredEmail(m.tenantSeq(), List.of(toDto(m)), m.locale());
        }
    }

    private static ShareTargetAddedEmailDto toDto(MailMessage.ShareTargetAdded m) {
        return ShareTargetAddedEmailDto.builder()
                .tenantSeq(m.tenantSeq())
                .locale(m.locale())
                .recipientEmails(List.of(m.toEmail()))
                .requestUserId(m.requestUserId())
                .requestUserName(m.requestUserName())
                .resourceType(m.resourceType())
                .resourceName(m.resourceName())
                .build();
    }

    private UserPasswordResetEmailDto toDto(MailMessage.PasswordReset m) {
        String domain = clientDomainService.getDomain(m.tenantSeq());
        return UserPasswordResetEmailDto.builder()
                .tenantSeq(m.tenantSeq())
                .locale(m.locale())
                .toEmail(m.toEmail())
                .userName(m.userName())
                .serviceName(m.serviceName())
                .resetLink(domain + "/reset-password?t=" + m.token())
                .logoUrl(domain + "/branding/images/email-logo")
                .build();
    }

    private UserCsvRegisteredEmailDto toDto(MailMessage.UserRegistered m) {
        String domain = clientDomainService.getDomain(m.tenantSeq());
        return UserCsvRegisteredEmailDto.builder()
                .recipientEmail(m.toEmail())
                .baseUrl(domain)
                .loginUrl(StringUtil.buildUrl(domain + appFrontProperty.loginPath()))
                .pw(m.password())
                .serviceName(m.serviceName())
                .build();
    }
}
