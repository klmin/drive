package com.stowbase.notification.email.template.converter;

import com.stowbase.notification.email.template.enums.EmailTemplateKey;
import com.stowbase.notification.email.template.query.EmailTemplateFindQuery;
import java.util.Locale;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface EmailTemplateConverter {

    EmailTemplateFindQuery toEmailTemplateFindQuery(EmailTemplateKey templateKey, Locale locale);
}
