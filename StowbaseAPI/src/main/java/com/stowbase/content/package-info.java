/** 문서 AI·개인정보·악성코드 검사·썸네일·OCR */
@ApplicationModule(
        type = ApplicationModule.Type.OPEN,
        allowedDependencies = {"common", "audit", "platform", "identity", "notification", "drive"})
package com.stowbase.content;

import org.springframework.modulith.ApplicationModule;
