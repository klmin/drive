/** 사용자·테넌트·인증·SSO·MFA·OAuth2·API 키 */
@ApplicationModule(
        type = ApplicationModule.Type.OPEN,
        allowedDependencies = {"common", "audit", "platform"})
package com.stowbase.identity;

import org.springframework.modulith.ApplicationModule;
