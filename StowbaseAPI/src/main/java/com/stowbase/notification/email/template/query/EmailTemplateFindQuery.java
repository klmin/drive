package com.stowbase.notification.email.template.query;

import com.stowbase.notification.email.template.enums.EmailTemplateKey;
import java.util.Locale;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class EmailTemplateFindQuery {
    private EmailTemplateKey templateKey;
    private Locale locale;
}
