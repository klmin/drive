/** 라이선스·브랜딩·베이스 도메인·시스템 설정 */
@ApplicationModule(
        type = ApplicationModule.Type.OPEN,
        allowedDependencies = {"common", "audit"})
package com.stowbase.platform;

import org.springframework.modulith.ApplicationModule;
