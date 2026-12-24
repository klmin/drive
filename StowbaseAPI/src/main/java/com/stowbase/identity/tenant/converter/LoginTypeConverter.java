package com.stowbase.identity.tenant.converter;

import com.stowbase.identity.tenant.enums.LoginType;
import org.springframework.core.convert.converter.Converter;
import org.springframework.stereotype.Component;

@Component
public class LoginTypeConverter implements Converter<String, LoginType> {
    @Override
    public LoginType convert(String source) {
        return LoginType.from(source);
    }
}
