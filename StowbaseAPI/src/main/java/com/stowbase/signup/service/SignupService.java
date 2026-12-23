package com.stowbase.signup.service;

import com.stowbase.signup.dto.SignupDto;
import com.stowbase.signup.result.SignupResult;
import com.stowbase.user.enums.SignupType;

public interface SignupService {
    SignupType supports();

    SignupResult signup(SignupDto dto);
}
