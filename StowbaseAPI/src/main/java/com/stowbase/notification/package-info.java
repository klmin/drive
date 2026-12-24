/** 알림·메일·SMTP */
@ApplicationModule(
        type = ApplicationModule.Type.OPEN,
        allowedDependencies = {"common", "audit", "platform", "identity"})
package com.stowbase.notification;

import org.springframework.modulith.ApplicationModule;
