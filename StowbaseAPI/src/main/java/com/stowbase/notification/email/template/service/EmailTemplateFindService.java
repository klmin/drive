package com.stowbase.notification.email.template.service;

import com.stowbase.notification.email.template.data.EmailTemplateData;
import com.stowbase.notification.email.template.enums.EmailTemplateKey;
import java.util.Locale;

public interface EmailTemplateFindService {

    EmailTemplateData findByTemplateKeyAndLocale(EmailTemplateKey templateKey, Locale locale);
}
