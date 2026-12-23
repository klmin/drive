package com.stowbase.application.document.command;

import com.stowbase.document.enums.DocumentTemplateType;
import lombok.Builder;

@Builder
public record DocumentCreateCommand
(
    Integer targetUserSeq,
    Long parentFolderSeq,
    DocumentTemplateType templateType
)
{
}
