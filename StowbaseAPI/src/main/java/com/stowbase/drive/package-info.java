/** 파일·폴더·공유·권한·휴지통·버전·업로드·용량·스토리지·웹오피스 */
@ApplicationModule(
        type = ApplicationModule.Type.OPEN,
        allowedDependencies = {"common", "audit", "platform", "identity", "notification"})
package com.stowbase.drive;

import org.springframework.modulith.ApplicationModule;
