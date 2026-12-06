package edu.kennesaw.knowledgebridge_api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record MeetingAnalysisRequest(
        @NotBlank
        @Pattern(regexp = "^[a-z0-9]+(?:-[a-z0-9]+)*$",
                message = "must contain lowercase letters, numbers and single hyphens only")
        String meetingSlug,

        @NotBlank
        @Pattern(regexp = "^[A-Z][A-Z0-9_]*$",
                message = "must start with an uppercase letter and contain uppercase letters, numbers or underscores only")
        String projectKey
) {
}
