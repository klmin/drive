package com.stowbase.email.template.query;

import com.stowbase.email.template.enums.EmailTemplateKey;
import java.util.Locale;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class EmailTemplateFindQuery {
    private EmailTemplateKey templateKey;
    private Locale locale;
}
