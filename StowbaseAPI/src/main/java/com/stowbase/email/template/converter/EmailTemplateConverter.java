package com.stowbase.email.template.converter;

import com.stowbase.email.template.enums.EmailTemplateKey;
import com.stowbase.email.template.query.EmailTemplateFindQuery;
import org.mapstruct.Mapper;

import java.util.Locale;

@Mapper(componentModel = "spring")
public interface EmailTemplateConverter {
    
    EmailTemplateFindQuery toEmailTemplateFindQuery(EmailTemplateKey templateKey, Locale locale);
}
