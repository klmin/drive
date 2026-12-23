package com.stowbase.email.template.query;

import com.stowbase.email.template.enums.EmailTemplateKey;
import lombok.Builder;
import lombok.Getter;

import java.util.Locale;

@Getter
@Builder
public class EmailTemplateFindQuery {
    private EmailTemplateKey templateKey;
    private Locale locale;
}
