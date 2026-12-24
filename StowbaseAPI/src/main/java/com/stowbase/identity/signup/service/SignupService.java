package com.stowbase.identity.signup.service;

import com.stowbase.identity.signup.dto.SignupDto;
import com.stowbase.identity.signup.result.SignupResult;
import com.stowbase.identity.user.enums.SignupType;

public interface SignupService {
    SignupType supports();

    SignupResult signup(SignupDto dto);
}
