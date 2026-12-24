/** 감사 로그 기록·보존·조회 */
@ApplicationModule(
        type = ApplicationModule.Type.OPEN,
        allowedDependencies = {"common"})
package com.stowbase.audit;

import org.springframework.modulith.ApplicationModule;
