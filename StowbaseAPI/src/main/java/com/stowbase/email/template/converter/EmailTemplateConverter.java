package com.stowbase.email.template.converter;

import com.stowbase.email.template.enums.EmailTemplateKey;
import com.stowbase.email.template.query.EmailTemplateFindQuery;
import java.util.Locale;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface EmailTemplateConverter {

    EmailTemplateFindQuery toEmailTemplateFindQuery(EmailTemplateKey templateKey, Locale locale);
}
