package edu.kennesaw.knowledgebridge_api.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(JsonInclude.Include.ALWAYS)
public record MeetingAnalysisResponse(
        @JsonProperty(required = true) @NotBlank String meetingSlug,
        @JsonProperty(required = true) @NotBlank String projectKey,
        @JsonProperty(required = true) @NotBlank String meetingSummary,
        @JsonProperty(required = true) @NotNull List<@NotNull @Valid Decision> decisions,
        @JsonProperty(required = true) @NotNull List<@NotNull @Valid ActionItem> actionItems,
        @JsonProperty(required = true) @NotNull List<@NotNull @Valid RequirementCandidate> requirementCandidates,
        @JsonProperty(required = true) @NotNull List<@NotBlank String> clarifyingQuestions,
        @JsonProperty(required = true) @NotNull @Valid JiraRecommendation jiraRecommendation
) {
    public MeetingAnalysisResponse {
        decisions = decisions == null ? List.of() : List.copyOf(decisions);
        actionItems = actionItems == null ? List.of() : List.copyOf(actionItems);
        requirementCandidates = requirementCandidates == null ? List.of() : List.copyOf(requirementCandidates);
        clarifyingQuestions = clarifyingQuestions == null ? List.of() : List.copyOf(clarifyingQuestions);
        if (jiraRecommendation != null && Boolean.TRUE.equals(jiraRecommendation.recommended())
                && (!clarifyingQuestions.isEmpty() || requirementCandidates.stream()
                .anyMatch(candidate -> !candidate.missingInformation().isEmpty()))) {
            jiraRecommendation = new JiraRecommendation(
                    false, jiraRecommendation.suggestedAction(), jiraRecommendation.reason());
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Decision(
            @JsonProperty(required = true) @NotBlank String description,
            @Pattern(regexp = "\\d{2}:[0-5]\\d:[0-5]\\d") String sourceTimestamp
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record ActionItem(
            @JsonProperty(required = true) @NotBlank String description,
            String owner,
            String dueDate,
            @Pattern(regexp = "\\d{2}:[0-5]\\d:[0-5]\\d") String sourceTimestamp
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record RequirementCandidate(
            @JsonProperty(required = true) @NotNull @Pattern(regexp = "Epic|Story|Task|Bug") String suggestedType,
            @JsonProperty(required = true) @NotBlank String summary,
            @JsonProperty(required = true) @NotBlank String description,
            @JsonProperty(required = true) @NotNull List<@NotBlank String> acceptanceCriteria,
            @Pattern(regexp = "High|Medium|Low") String priority,
            @JsonProperty(required = true) @NotNull @Pattern(regexp = "High|Medium|Low") String confidence,
            @JsonProperty(required = true) @NotNull List<@NotBlank String> missingInformation,
            @Pattern(regexp = "\\d{2}:[0-5]\\d:[0-5]\\d") String sourceTimestamp
    ) {
        public RequirementCandidate {
            acceptanceCriteria = acceptanceCriteria == null ? List.of() : List.copyOf(acceptanceCriteria);
            missingInformation = missingInformation == null ? List.of() : List.copyOf(missingInformation);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record JiraRecommendation(
            @JsonProperty(required = true) @NotNull Boolean recommended,
            @JsonProperty(required = true) @NotNull @Pattern(regexp = "CREATE|LINK_EXISTING|CLARIFY|NONE") String suggestedAction,
            @JsonProperty(required = true) @NotBlank String reason
    ) {
        public JiraRecommendation {
            if (recommended != null && ("CLARIFY".equals(suggestedAction) || "NONE".equals(suggestedAction))) {
                recommended = false;
            }
        }
    }
}
