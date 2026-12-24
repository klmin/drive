package com.stowbase.drive.adapter.in.web.trash.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

public record TrashFolderRestoreRequest(
        @Schema(
                title = "Restore to original folder",
                description =
                        "Use true to restore to the original parent folder, or false to restore to the Drive root.")
        @NotNull
        Boolean pe) {}
