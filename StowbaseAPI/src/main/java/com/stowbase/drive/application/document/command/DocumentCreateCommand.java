package com.stowbase.drive.application.document.command;

import com.stowbase.drive.document.enums.DocumentTemplateType;
import lombok.Builder;

@Builder
public record DocumentCreateCommand(Integer targetUserSeq, Long parentFolderSeq, DocumentTemplateType templateType) {}
