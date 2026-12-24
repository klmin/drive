package com.stowbase.identity.mfa.properties;

import com.stowbase.common.StowbaseIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

@StowbaseIntegrationTest
class MfaPropertyTest {

    @Autowired
    public MfaProperty mfaProperty;

    @Test
    void test() {
        System.out.println("mfaProperty : " + mfaProperty);
    }
}
