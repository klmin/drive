package com.stowbase.email.template.service;

import com.stowbase.email.template.data.EmailTemplateData;
import com.stowbase.email.template.enums.EmailTemplateKey;

import java.util.Locale;

public interface EmailTemplateFindService {
    
    EmailTemplateData findByTemplateKeyAndLocale(EmailTemplateKey templateKey, Locale locale);
    
}
