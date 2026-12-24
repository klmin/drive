package com.stowbase.content.adapter.in.web.admin.pii.request;

import com.stowbase.content.pii.policy.PiiSharePolicy;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

public record PiiSettingRequest(
        @Schema(
                title = "Detect personal data",
                description =
                        "Extract the text of every uploaded or changed file and look for personal data such as resident registration, card and account numbers. Disabled by default. Text stays on the server; it is not sent to the embedding API.")
        @NotNull
        Boolean scanEnabled,

        @Schema(
                title = "Sharing outside the organization",
                description =
                        "What happens when a file or folder with high-risk personal data is shared by public link or with users of another organization: OFF does nothing, WARN asks the user to confirm (default), BLOCK refuses. Applies only while detection is enabled.")
        @NotNull
        PiiSharePolicy sharePolicy) {}
