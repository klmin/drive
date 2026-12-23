package com.stowbase.notification.email.template.service.impl;

import com.stowbase.notification.email.template.converter.EmailTemplateConverter;
import com.stowbase.notification.email.template.data.EmailTemplateData;
import com.stowbase.notification.email.template.enums.EmailTemplateKey;
import com.stowbase.notification.email.template.repository.EmailTemplateQueryRepository;
import com.stowbase.notification.email.template.service.EmailTemplateFindService;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class DefaultEmailTemplateFindService implements EmailTemplateFindService {

    private final EmailTemplateConverter emailTemplateConverter;
    private final EmailTemplateQueryRepository emailTemplateQueryRepository;

    @Override
    public EmailTemplateData findByTemplateKeyAndLocale(EmailTemplateKey templateKey, Locale locale) {
        var emailTemplateFindQuery = emailTemplateConverter.toEmailTemplateFindQuery(templateKey, locale);
        return emailTemplateQueryRepository.findByTemplateKeyAndLocale(emailTemplateFindQuery);
    }
}
