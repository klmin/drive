package com.stowbase.identity.user.validation;

import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.identity.user.exception.UserErrorCode;
import java.util.regex.Pattern;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public class EmailValidator {

    private static final String EMAIL_PATTERN =
            "^[a-zA-Z0-9_+&*-]+(?:\\." + "[a-zA-Z0-9_+&*-]+)*@" + "(?:[a-zA-Z0-9-]+\\.)+[a-z" + "A-Z]{2,7}$";

    private static final Pattern EMAIL_MATCHER = Pattern.compile(EMAIL_PATTERN);

    public static void validateOrThrow(String value) {
        if (!isValid(value)) {
            throw ApiRuntimeException.type(UserErrorCode.INVALID_EMAIL_FORMAT);
        }
    }

    public static boolean isValid(String email) {
        return EMAIL_MATCHER.matcher(email).matches();
    }
}
