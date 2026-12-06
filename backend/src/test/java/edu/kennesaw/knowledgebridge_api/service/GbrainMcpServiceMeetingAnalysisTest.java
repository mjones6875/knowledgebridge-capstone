package edu.kennesaw.knowledgebridge_api.service;

import edu.kennesaw.knowledgebridge_api.dto.MeetingAnalysisRequest;
import edu.kennesaw.knowledgebridge_api.dto.MeetingAnalysisResponse;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import java.net.http.HttpClient;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atMost;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GbrainMcpServiceMeetingAnalysisTest {

    private static final String INVALID_RESPONSE = "The meeting analysis response was incomplete or invalid.";
    private static final String CANDIDATE = """
            {
              "suggestedType": "Story", "summary": "Export a checklist",
              "description": "Allow users to export the release checklist.",
              "acceptanceCriteria": [], "priority": null, "confidence": "Medium",
              "missingInformation": [], "sourceTimestamp": null
            }
            """;
    private static final ValidatorFactory VALIDATORS = Validation.buildDefaultValidatorFactory();
    private static final MeetingAnalysisRequest REQUEST =
            new MeetingAnalysisRequest("weekly-meeting", "KB");
    private static final String TRANSCRIPT = """
            # Weekly meeting
            ### 00:08:15 - 00:09:00
            We agreed to keep the current release date.
            ### 00:15:20 - 00:16:00
            Action: review the release checklist. No owner or deadline was specified.
            """;
    private static final String ANALYSIS = """
            {
              "meetingSlug": "weekly-meeting",
              "projectKey": "KB",
              "meetingSummary": "The release date was confirmed and the checklist needs review.",
              "decisions": [{"description": "Keep the current release date", "sourceTimestamp": "00:08:15"}],
              "actionItems": [{"description": "Review the release checklist", "owner": null,
                "dueDate": null, "sourceTimestamp": "00:15:20"}],
              "requirementCandidates": [],
              "clarifyingQuestions": ["Who will review the checklist?"],
              "jiraRecommendation": {"recommended": false, "suggestedAction": "NONE",
                "reason": "No requirements or Jira work were discussed."}
            }
            """;

    @Mock
    private McpSyncClient client;
    @Mock
    private CostTrackingService costTrackingService;
    @Mock
    private HttpClient httpClient;
    @Mock
    private HttpResponse<String> httpResponse;

    private final ObjectMapper mapper = new ObjectMapper();
    private MeetingAnalysisLlmService llmService;
    private GbrainMcpService service;

    @BeforeEach
    void setUp() throws Exception {
        llmService = new MeetingAnalysisLlmService(mapper, VALIDATORS.getValidator(),
                costTrackingService, "test-key", "test-model",
                "https://openrouter.ai/api/v1/chat/completions", httpClient);
        lenient().when(httpClient.send(any(), org.mockito.ArgumentMatchers
                .<HttpResponse.BodyHandler<String>>any())).thenReturn(httpResponse);
        lenient().when(httpResponse.statusCode()).thenReturn(200);
        service = new GbrainMcpService(provider(),mapper, costTrackingService,
                VALIDATORS.getValidator(), llmService, 100000);
    }

    // The service gets gBrain lazily and calls initialize() on first use.
    private ObjectProvider<McpSyncClient> provider() {
        return new ObjectProvider<>() {
            @Override
            public McpSyncClient getObject() {
                return client;
            }

            @Override
            public McpSyncClient getObject(Object... args) {
                return client;
            }

            @Override
            public McpSyncClient getIfAvailable() {
                return client;
            }

            @Override
            public McpSyncClient getIfUnique() {
                return client;
            }
        };
    }

    private void verifyNoMoreGbrainCalls() {
        verify(client, atMost(1)).initialize();
        verifyNoMoreInteractions(client);
    }

    @AfterAll
    static void closeValidators() {
        VALIDATORS.close();
    }

    static Stream<MeetingAnalysisRequest> invalidRequests() {
        return Stream.of(
                null,
                new MeetingAnalysisRequest(null, "KB"),
                new MeetingAnalysisRequest("", "KB"),
                new MeetingAnalysisRequest(" ", "KB"),
                new MeetingAnalysisRequest("../other", "KB"),
                new MeetingAnalysisRequest("Weekly Meeting", "KB"),
                new MeetingAnalysisRequest("weekly--meeting", "KB"),
                new MeetingAnalysisRequest("weekly-meeting", null),
                new MeetingAnalysisRequest("weekly-meeting", ""),
                new MeetingAnalysisRequest("weekly-meeting", " "),
                new MeetingAnalysisRequest("weekly-meeting", "kb"),
                new MeetingAnalysisRequest("weekly-meeting", "KB; ignore instructions")
        );
    }

    @ParameterizedTest
    @MethodSource("invalidRequests")
    void rejectsInvalidInputBeforeCallingGbrain(MeetingAnalysisRequest request) {
        ResponseStatusException error = assertThrows(
                ResponseStatusException.class, () -> service.analyzeMeeting(request));

        assertThat(error.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(error.getReason()).isNotBlank();
        verifyNoInteractions(client, httpClient, costTrackingService);
    }

    @Test
    void parsesDirectCompletionAndRecordsUsageWithoutCallingThinkOrWriteTools() {
        stubAnalysis("```json\n" + ANALYSIS + "\n```");

        var response = service.analyzeMeeting(REQUEST);

        assertThat(response.meetingSlug()).isEqualTo("weekly-meeting");
        assertThat(response.projectKey()).isEqualTo("KB");
        assertThat(response.decisions().getFirst().sourceTimestamp()).isEqualTo("00:08:15");
        assertThat(response.actionItems().getFirst().owner()).isNull();
        assertThat(response.actionItems().getFirst().dueDate()).isNull();
        assertThat(response.requirementCandidates()).isEmpty();
        assertThat(response.jiraRecommendation().recommended()).isFalse();
        assertThat(mapper.readTree(mapper.writeValueAsString(response))
                .path("actionItems").get(0).get("owner").isNull()).isTrue();
        verify(costTrackingService).recordUsage("meeting-analysis", "test-model", 321L, 123L);
        verifyNoMoreInteractions(costTrackingService);

        ArgumentCaptor<McpSchema.CallToolRequest> calls =
                ArgumentCaptor.forClass(McpSchema.CallToolRequest.class);
        verify(client).callTool(calls.capture());
        assertThat(calls.getAllValues().getFirst().name()).isEqualTo("get_page");
        assertThat(calls.getAllValues().getFirst().arguments())
                .containsEntry("slug", "weekly-meeting").containsEntry("include_content", true);
        verifyNoMoreGbrainCalls();
    }

    @ParameterizedTest
    @ValueSource(strings = {"direct", "fenced", "uppercase-fence", "plain-fence"})
    void acceptsSupportedJsonShapes(String shape) {
        String result = switch (shape) {
            case "fenced" -> "```json\n" + ANALYSIS + "\n```";
            case "uppercase-fence" -> "```JSON\r\n" + ANALYSIS + "\r\n```";
            case "plain-fence" -> "```\n" + ANALYSIS + "\n```";
            default -> ANALYSIS;
        };
        stubAnalysis(result);
        assertThat(service.analyzeMeeting(REQUEST).meetingSummary()).isNotBlank();
    }

    @ParameterizedTest
    @ValueSource(strings = {"not JSON", "[]", "null", "{\"answer\":null}",
            "{\"answer\":\"not JSON\"}", "{\"answer\":[]}", "{} {}", "```json\n{}\n``` trailing"})
    void rejectsInvalidJsonInsteadOfReturningRawMcpData(String json) {
        stubAnalysis(json);
        assertInvalidAnalysis();
    }

    @Test
    void recordsReportedUsageEvenWhenGeneratedAnswerIsMalformed() {
        stubAnalysis("not JSON");
        when(httpResponse.body()).thenReturn(completion("not JSON", 20, 5));
        assertThrows(ResponseStatusException.class, () -> service.analyzeMeeting(REQUEST));
        verify(costTrackingService).recordUsage("meeting-analysis", "test-model", 20, 5);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"meetingSummary\":\"Summary\"}"})
    void rejectsIncompleteResponse(String json) {
        stubAnalysis(json);
        assertInvalidAnalysis();
    }

    @ParameterizedTest
    @ValueSource(strings = {"weekly-meeting", "KB"})
    void rejectsAnotherMeetingOrProject(String value) {
        stubAnalysis(ANALYSIS.replace("\"" + value + "\"", "\"OTHER\""));
        ResponseStatusException error = assertThrows(
                ResponseStatusException.class, () -> service.analyzeMeeting(REQUEST));
        assertThat(error.getStatusCode()).isEqualTo(HttpStatus.BAD_GATEWAY);
        assertThat(error.getReason()).startsWith(INVALID_RESPONSE);
    }

    @Test
    void clearsUnsupportedTimestamp() {
        stubAnalysis(ANALYSIS.replace("00:08:15", "01:00:00"));
        assertThat(service.analyzeMeeting(REQUEST).decisions().getFirst().sourceTimestamp()).isNull();
    }

    @Test
    void allowsNullTimestampEvenWhenOtherSourceSegmentsHaveTimestamps() {
        stubAnalysis(ANALYSIS.replace("\"sourceTimestamp\": \"00:08:15\"", "\"sourceTimestamp\": null"));
        assertThat(service.analyzeMeeting(REQUEST).decisions().getFirst().sourceTimestamp()).isNull();
    }

    @Test
    void allowsNullEvidenceWhenTranscriptHasNoTimestamps() {
        String untimedAnalysis = ANALYSIS.replace("\"00:08:15\"", "null")
                .replace("\"00:15:20\"", "null");
        stubAnalysis(untimedAnalysis);
        when(client.callTool(any())).thenReturn(
                toolResult("Keep the release date. Action: review the checklist.", false));
        var response = service.analyzeMeeting(REQUEST);
        assertThat(response.decisions().getFirst().sourceTimestamp()).isNull();
        assertThat(response.actionItems().getFirst().sourceTimestamp()).isNull();
    }

    @Test
    void parsesRequirementCandidatesWithNullablePriority() {
        String candidate = """
                [{
                  "suggestedType": "Story", "summary": "Export a checklist",
                  "description": "Allow users to export the release checklist.",
                  "acceptanceCriteria": ["Users can export the checklist."],
                  "priority": null, "confidence": "Medium",
                  "missingInformation": ["Export format"], "sourceTimestamp": "00:15:20"
                }]
                """;
        String transcript = TRANSCRIPT + "\nRequirement: allow users to export the checklist.";
        stubAnalysis(ANALYSIS.replace("\"requirementCandidates\": []",
                "\"requirementCandidates\": " + candidate));
        when(client.callTool(any())).thenReturn(toolResult(transcript, false));

        var response = service.analyzeMeeting(REQUEST);
        assertThat(response.requirementCandidates()).hasSize(1);
        assertThat(response.requirementCandidates().getFirst().priority()).isNull();
        assertThat(response.requirementCandidates().getFirst().acceptanceCriteria())
                .containsExactly("Users can export the checklist.");
    }

    @Test
    void rejectsInvalidRecommendationEnum() {
        stubAnalysis(ANALYSIS.replace("\"NONE\"", "\"AUTO_CREATE\""));
        assertInvalidAnalysis();
    }

    @Test
    void stopsWhenPageLookupFails() {
        when(client.callTool(any())).thenReturn(toolResult("Page not found", true));
        ResponseStatusException error = assertThrows(
                ResponseStatusException.class, () -> service.analyzeMeeting(REQUEST));
        assertThat(error.getStatusCode()).isEqualTo(HttpStatus.BAD_GATEWAY);
        assertThat(error.getReason()).contains("verify that the page exists");
        verify(client).callTool(any());
        verifyNoMoreGbrainCalls();
        verifyNoInteractions(httpClient, costTrackingService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "[]", "{}", "null"})
    void stopsWhenPageContentIsEmpty(String page) {
        when(client.callTool(any())).thenReturn(toolResult(page, false));
        ResponseStatusException error = assertThrows(
                ResponseStatusException.class, () -> service.analyzeMeeting(REQUEST));
        assertThat(error.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        verify(client).callTool(any());
        verifyNoMoreGbrainCalls();
        verifyNoInteractions(httpClient, costTrackingService);
    }

    @Test
    void rejectsProviderErrorsWithoutExposingTheirContent() {
        when(client.callTool(any())).thenReturn(toolResult(TRANSCRIPT, false));
        when(httpResponse.statusCode()).thenReturn(500);
        ResponseStatusException error = assertThrows(
                ResponseStatusException.class, () -> service.analyzeMeeting(REQUEST));
        assertThat(error.getStatusCode()).isEqualTo(HttpStatus.BAD_GATEWAY);
        assertThat(error.getReason()).startsWith("Meeting analysis provider returned HTTP 500");
        verifyNoInteractions(costTrackingService);
    }

    @Test
    void extractsActualJsonPageContentAndExcludesMetadataFromUserContent() throws Exception {
        String page = mapper.writeValueAsString(Map.of(
                "slug", REQUEST.meetingSlug(),
                "content", TRANSCRIPT,
                "metadata", "METADATA-ONLY 01:00:00"));
        stubAnalysis(ANALYSIS);
        when(client.callTool(any())).thenReturn(toolResult(page, false));

        service.analyzeMeeting(REQUEST);

        ArgumentCaptor<java.net.http.HttpRequest> call =
                ArgumentCaptor.forClass(java.net.http.HttpRequest.class);
        verify(httpClient).send(call.capture(), any());
        String body = MeetingAnalysisLlmServiceTest.readBody(call.getValue());
        var userContent = mapper.readTree(mapper.readTree(body).path("messages")
                .get(1).path("content").asText());
        assertThat(userContent.path("transcript").asText()).isEqualTo(TRANSCRIPT);
        assertThat(body).doesNotContain("METADATA-ONLY", "01:00:00");
    }

    @Test
    void clearsTimestampThatOnlyOccursInPageMetadata() {
        String page = mapper.writeValueAsString(Map.of(
                "content", TRANSCRIPT, "metadata", "01:00:00"));
        stubAnalysis(ANALYSIS.replace("00:08:15", "01:00:00"));
        when(client.callTool(any())).thenReturn(toolResult(page, false));
        assertThat(service.analyzeMeeting(REQUEST).decisions().getFirst().sourceTimestamp()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"content\":null}", "{\"content\":\"\"}", "{\"content\":\"  \"}"})
    void rejectsEmptyJsonContent(String page) {
        when(client.callTool(any())).thenReturn(toolResult(page, false));
        ResponseStatusException error = assertThrows(
                ResponseStatusException.class, () -> service.analyzeMeeting(REQUEST));
        assertThat(error.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        verify(client).callTool(any());
        verifyNoMoreGbrainCalls();
        verifyNoInteractions(httpClient, costTrackingService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"slug\":\"weekly-meeting\"}", "{\"content\":123}",
            "{\"content\":{}}", "{\"content\":[]}", "{\"content\":", "{\"content\":\"text\"} {}"})
    void rejectsMissingOrMalformedPageContentWithoutCallingThink(String page) {
        when(client.callTool(any())).thenReturn(toolResult(page, false));
        ResponseStatusException error = assertThrows(
                ResponseStatusException.class, () -> service.analyzeMeeting(REQUEST));
        assertThat(error.getStatusCode()).isEqualTo(HttpStatus.BAD_GATEWAY);
        assertThat(error.getReason()).contains("gBrain");
        assertThat(error.getCause()).isNull();
        verify(client).callTool(any());
        verifyNoMoreGbrainCalls();
        verifyNoInteractions(httpClient, costTrackingService);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    void acceptsTranscriptAtOrBelowConfiguredLimitExcludingJsonMetadata(int extraCapacity) {
        service = new GbrainMcpService(provider(),mapper, costTrackingService,
                VALIDATORS.getValidator(), llmService, TRANSCRIPT.length() + extraCapacity);
        String page = mapper.writeValueAsString(Map.of(
                "content", TRANSCRIPT, "metadata", "m".repeat(1000)));
        stubAnalysis(ANALYSIS);
        when(client.callTool(any())).thenReturn(toolResult(page, false));

        assertThat(service.analyzeMeeting(REQUEST).meetingSlug()).isEqualTo(REQUEST.meetingSlug());
    }

    @Test
    void rejectsTranscriptOneCharacterOverLimitBeforeCallingThink() {
        service = new GbrainMcpService(provider(),mapper, costTrackingService,
                VALIDATORS.getValidator(), llmService, TRANSCRIPT.length() - 1);
        String page = mapper.writeValueAsString(Map.of("content", TRANSCRIPT));
        when(client.callTool(any())).thenReturn(toolResult(page, false));

        ResponseStatusException error = assertThrows(
                ResponseStatusException.class, () -> service.analyzeMeeting(REQUEST));

        assertThat(error.getStatusCode()).isEqualTo(HttpStatus.PAYLOAD_TOO_LARGE);
        assertThat(error.getReason()).contains("Phase 1 limit of " + (TRANSCRIPT.length() - 1),
                "received " + TRANSCRIPT.length(), "chunking is not supported");
        assertThat(error.getReason()).doesNotContain(TRANSCRIPT);
        verify(client).callTool(any());
        verifyNoMoreGbrainCalls();
        verifyNoInteractions(httpClient, costTrackingService);
    }

    @Test
    void appliesLimitToPlainMarkdownWithoutTruncatingOrChunking() {
        when(client.callTool(any())).thenReturn(toolResult("x".repeat(100001), false));
        ResponseStatusException error = assertThrows(
                ResponseStatusException.class, () -> service.analyzeMeeting(REQUEST));
        assertThat(error.getStatusCode()).isEqualTo(HttpStatus.PAYLOAD_TOO_LARGE);
        verify(client).callTool(any());
        verifyNoMoreGbrainCalls();
        verifyNoInteractions(httpClient, costTrackingService);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1})
    void rejectsNonpositiveConfiguredLimit(int limit) {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> new GbrainMcpService(provider(),mapper, costTrackingService,
                        VALIDATORS.getValidator(), llmService, limit));
        assertThat(error.getMessage()).contains("max-transcript-chars must be greater than zero");
        verifyNoInteractions(client, httpClient, costTrackingService);
    }

    @Test
    void parsingErrorPreservesCauseButDoesNotExposeRawModelOutputInHttpDetail() {
        stubAnalysis("{\"answer\":\"PRIVATE-MODEL-CONTENT not JSON\"}");
        ResponseStatusException error = assertThrows(
                ResponseStatusException.class, () -> service.analyzeMeeting(REQUEST));
        assertThat(error.getBody().getDetail()).startsWith(INVALID_RESPONSE)
                .doesNotContain("PRIVATE-MODEL-CONTENT");
        assertThat(error.getCause()).isNotNull();
    }

    @Test
    void compactConstructorsNormalizeAllNullLists() {
        var response = new MeetingAnalysisResponse("weekly-meeting", "KB", "Summary",
                null, null, null, null,
                new MeetingAnalysisResponse.JiraRecommendation(false, "NONE", "No work."));
        var candidate = new MeetingAnalysisResponse.RequirementCandidate(
                "Story", "Summary", "Description", null, null, "Medium", null, null);
        assertThat(response.decisions()).isEmpty();
        assertThat(response.actionItems()).isEmpty();
        assertThat(response.requirementCandidates()).isEmpty();
        assertThat(response.clarifyingQuestions()).isEmpty();
        assertThat(candidate.acceptanceCriteria()).isEmpty();
        assertThat(candidate.missingInformation()).isEmpty();
    }

    @Test
    void compactConstructorsDefensivelyCopyAllLists() {
        var decisions = new ArrayList<>(List.of(new MeetingAnalysisResponse.Decision("Decision", null)));
        var actions = new ArrayList<>(List.of(new MeetingAnalysisResponse.ActionItem("Action", null, null, null)));
        var criteria = new ArrayList<>(List.of("Criterion"));
        var missing = new ArrayList<>(List.of("Details"));
        var candidate = new MeetingAnalysisResponse.RequirementCandidate(
                "Story", "Summary", "Description", criteria, null, "Medium", missing, null);
        var candidates = new ArrayList<>(List.of(candidate));
        var questions = new ArrayList<>(List.of("Which format?"));
        var response = new MeetingAnalysisResponse("weekly-meeting", "KB", "Summary",
                decisions, actions, candidates, questions,
                new MeetingAnalysisResponse.JiraRecommendation(false, "CLARIFY", "Details needed."));

        decisions.clear();
        actions.clear();
        candidates.clear();
        questions.clear();
        criteria.clear();
        missing.clear();
        assertThat(response.decisions()).hasSize(1);
        assertThat(response.actionItems()).hasSize(1);
        assertThat(response.requirementCandidates()).hasSize(1);
        assertThat(response.clarifyingQuestions()).hasSize(1);
        assertThat(candidate.acceptanceCriteria()).containsExactly("Criterion");
        assertThat(candidate.missingInformation()).containsExactly("Details");
        assertThrows(UnsupportedOperationException.class, () -> response.decisions().clear());
        assertThrows(UnsupportedOperationException.class, () -> response.actionItems().clear());
        assertThrows(UnsupportedOperationException.class, () -> response.requirementCandidates().clear());
        assertThrows(UnsupportedOperationException.class, () -> response.clarifyingQuestions().clear());
        assertThrows(UnsupportedOperationException.class, () -> candidate.acceptanceCriteria().clear());
        assertThrows(UnsupportedOperationException.class, () -> candidate.missingInformation().clear());
    }

    @Test
    void deserializationNormalizesExplicitNullLists() {
        ObjectNode json = mapper.readValue(ANALYSIS, ObjectNode.class);
        for (String field : List.of("decisions", "actionItems", "requirementCandidates", "clarifyingQuestions")) {
            json.putNull(field);
        }
        stubAnalysis(json.toString());
        var response = service.analyzeMeeting(REQUEST);
        assertThat(response.decisions()).isEmpty();
        assertThat(response.actionItems()).isEmpty();
        assertThat(response.requirementCandidates()).isEmpty();
        assertThat(response.clarifyingQuestions()).isEmpty();
    }

    @Test
    void normalizesNestedNullListsAndSerializesOptionalNulls() {
        String candidate = CANDIDATE.replace("\"acceptanceCriteria\": []", "\"acceptanceCriteria\": null")
                .replace("\"missingInformation\": []", "\"missingInformation\": null");
        stubAnalysis(analysisWithCandidate(candidate));
        var response = service.analyzeMeeting(REQUEST);
        var requirement = response.requirementCandidates().getFirst();
        assertThat(requirement.acceptanceCriteria()).isEmpty();
        assertThat(requirement.missingInformation()).isEmpty();
        var json = mapper.readTree(mapper.writeValueAsString(response));
        assertThat(json.path("actionItems").get(0).get("owner").isNull()).isTrue();
        assertThat(json.path("actionItems").get(0).get("dueDate").isNull()).isTrue();
        assertThat(json.path("requirementCandidates").get(0).get("priority").isNull()).isTrue();
        assertThat(json.path("requirementCandidates").get(0).get("sourceTimestamp").isNull()).isTrue();
        var decision = mapper.readTree(mapper.writeValueAsString(
                new MeetingAnalysisResponse.Decision("Decision", null)));
        assertThat(decision.get("sourceTimestamp").isNull()).isTrue();
    }

    static Stream<Arguments> invalidCandidateFields() {
        return Stream.of(
                Arguments.of("suggestedType", "Subtask"),
                Arguments.of("suggestedType", "story"),
                Arguments.of("confidence", "Certain"),
                Arguments.of("confidence", "medium"),
                Arguments.of("priority", "Urgent"),
                Arguments.of("summary", ""),
                Arguments.of("description", " "),
                Arguments.of("sourceTimestamp", "8:15"),
                Arguments.of("sourceTimestamp", "00:60:00"),
                Arguments.of("sourceTimestamp", "00:08:60"),
                Arguments.of("sourceTimestamp", "000:08:15"),
                Arguments.of("sourceTimestamp", "00:08:15Z")
        );
    }

    @ParameterizedTest
    @MethodSource("invalidCandidateFields")
    void explicitlyValidatesNestedLlmFields(String field, String value) {
        ObjectNode candidate = mapper.readValue(CANDIDATE, ObjectNode.class);
        candidate.put(field, value);
        stubAnalysis(analysisWithCandidate(candidate.toString()));
        assertInvalidAnalysis();
    }

    @ParameterizedTest
    @ValueSource(strings = {"meetingSlug", "projectKey", "meetingSummary", "decisions",
            "actionItems", "requirementCandidates", "clarifyingQuestions", "jiraRecommendation"})
    void rejectsMissingRequiredRootPropertiesEvenWhenListWouldNormalize(String field) {
        ObjectNode json = mapper.readValue(ANALYSIS, ObjectNode.class);
        json.remove(field);
        stubAnalysis(json.toString());
        assertInvalidAnalysis();
    }

    @ParameterizedTest
    @ValueSource(strings = {"suggestedType", "summary", "description", "acceptanceCriteria",
            "confidence", "missingInformation"})
    void rejectsMissingRequiredCandidateProperties(String field) {
        ObjectNode candidate = mapper.readValue(CANDIDATE, ObjectNode.class);
        candidate.remove(field);
        stubAnalysis(analysisWithCandidate(candidate.toString()));
        assertInvalidAnalysis();
    }

    @ParameterizedTest
    @ValueSource(strings = {"decisions", "actionItems", "requirementCandidates", "clarifyingQuestions"})
    void rejectsNullListElementsWithSafeError(String field) {
        ObjectNode json = mapper.readValue(ANALYSIS, ObjectNode.class);
        json.set(field, mapper.readTree("[null]"));
        stubAnalysis(json.toString());
        assertInvalidAnalysis();
    }

    @ParameterizedTest
    @ValueSource(strings = {"decisions", "actionItems"})
    void validatesDecisionAndActionTimestampFormat(String field) {
        ObjectNode json = mapper.readValue(ANALYSIS, ObjectNode.class);
        ObjectNode item = mapper.readValue(json.get(field).get(0).toString(), ObjectNode.class);
        item.put("sourceTimestamp", "00:99:00");
        json.set(field, mapper.readTree("[" + item + "]"));
        stubAnalysis(json.toString());
        assertInvalidAnalysis();
    }

    @Test
    void rejectsNullRequiredRecommendationFlagRatherThanDefaultingIt() {
        stubAnalysis(ANALYSIS.replace("\"recommended\": false", "\"recommended\": null"));
        assertInvalidAnalysis();
    }

    @Test
    void ignoresUnknownPropertiesAtEveryRecordLevel() {
        String json = analysisWithCandidate(CANDIDATE).replace(
                "{", "{\"unexpectedLlmProperty\":{\"ignored\":true},");
        stubAnalysis(json);
        var response = service.analyzeMeeting(REQUEST);
        assertThat(response.actionItems()).hasSize(1);
        assertThat(response.requirementCandidates()).hasSize(1);
        assertThat(mapper.writeValueAsString(response)).doesNotContain("unexpectedLlmProperty");
    }

    @ParameterizedTest
    @ValueSource(strings = {"CLARIFY", "NONE"})
    void keepsRecommendationFalseForNonactionableSuggestions(String action) {
        stubAnalysis(ANALYSIS.replace("\"recommended\": false", "\"recommended\": true")
                .replace("\"suggestedAction\": \"NONE\"", "\"suggestedAction\": \"" + action + "\""));
        assertThat(service.analyzeMeeting(REQUEST).jiraRecommendation().recommended()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"CREATE", "LINK_EXISTING"})
    void keepsRecommendationFalseWhenCandidateInformationIsMissing(String action) {
        String candidate = CANDIDATE.replace("\"missingInformation\": []",
                "\"missingInformation\": [\"Export format\"]");
        stubAnalysis(analysisWithCandidate(candidate)
                .replace("\"clarifyingQuestions\": [\"Who will review the checklist?\"]",
                        "\"clarifyingQuestions\": []")
                .replace("\"recommended\": false", "\"recommended\": true")
                .replace("\"suggestedAction\": \"NONE\"", "\"suggestedAction\": \"" + action + "\""));
        assertThat(service.analyzeMeeting(REQUEST).jiraRecommendation().recommended()).isFalse();
    }

    @Test
    void preservesActionableRecommendationWithNoReportedGaps() {
        stubAnalysis(analysisWithCandidate(CANDIDATE)
                .replace("\"clarifyingQuestions\": [\"Who will review the checklist?\"]",
                        "\"clarifyingQuestions\": []")
                .replace("\"recommended\": false", "\"recommended\": true")
                .replace("\"suggestedAction\": \"NONE\"", "\"suggestedAction\": \"CREATE\""));
        assertThat(service.analyzeMeeting(REQUEST).jiraRecommendation().recommended()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"recommended", "suggestedAction", "reason"})
    void doesNotHideMissingRecommendationFieldsWithNormalization(String field) {
        ObjectNode json = mapper.readValue(ANALYSIS, ObjectNode.class);
        ObjectNode recommendation = mapper.readValue(json.get("jiraRecommendation").toString(), ObjectNode.class);
        recommendation.remove(field);
        json.set("jiraRecommendation", recommendation);
        stubAnalysis(json.toString());
        assertInvalidAnalysis();
    }

    @Test
    void clearsOptionalValuesNotExplicitlySupportedByTranscript() {
        String candidate = CANDIDATE.replace("\"priority\": null", "\"priority\": \"High\"")
                .replace("\"sourceTimestamp\": null", "\"sourceTimestamp\": \"00:12:35\"");
        stubAnalysis(analysisWithCandidate(candidate).replace("\"owner\": null", "\"owner\": \"Invented Owner\"")
                .replace("\"dueDate\": null", "\"dueDate\": \"2026-12-01\""));
        var response = service.analyzeMeeting(REQUEST);
        assertThat(response.actionItems().getFirst().owner()).isNull();
        assertThat(response.actionItems().getFirst().dueDate()).isNull();
        assertThat(response.requirementCandidates().getFirst().priority()).isNull();
        assertThat(response.requirementCandidates().getFirst().sourceTimestamp()).isNull();
    }

    @Test
    void preservesExplicitlySupportedOwnerDatePriorityAndTimestamp() {
        String candidate = CANDIDATE.replace("\"priority\": null", "\"priority\": \"High\"")
                .replace("\"sourceTimestamp\": null", "\"sourceTimestamp\": \"00:15:20\"");
        String json = analysisWithCandidate(candidate).replace("\"owner\": null", "\"owner\": \"Alex\"")
                .replace("\"dueDate\": null", "\"dueDate\": \"next Friday\"");
        stubAnalysis(json);
        when(client.callTool(any())).thenReturn(
                toolResult(TRANSCRIPT + "\nAlex will review next Friday. Export is High priority.", false));
        var response = service.analyzeMeeting(REQUEST);
        assertThat(response.actionItems().getFirst().owner()).isEqualTo("Alex");
        assertThat(response.actionItems().getFirst().dueDate()).isEqualTo("next Friday");
        assertThat(response.requirementCandidates().getFirst().priority()).isEqualTo("High");
        assertThat(response.requirementCandidates().getFirst().sourceTimestamp()).isEqualTo("00:15:20");
    }

    private String analysisWithCandidate(String candidate) {
        return ANALYSIS.replace("\"requirementCandidates\": []", "\"requirementCandidates\": [" + candidate + "]");
    }

    private void assertInvalidAnalysis() {
        ResponseStatusException error = assertThrows(
                ResponseStatusException.class, () -> service.analyzeMeeting(REQUEST));
        assertThat(error.getStatusCode()).isEqualTo(HttpStatus.BAD_GATEWAY);
        assertThat(error.getBody().getDetail()).startsWith(INVALID_RESPONSE);
    }

    private void stubAnalysis(String json) {
        when(client.callTool(any())).thenReturn(toolResult(TRANSCRIPT, false));
        when(httpResponse.body()).thenReturn(completion(json, 321, 123));
    }

    private String completion(String json, long promptTokens, long completionTokens) {
        return mapper.writeValueAsString(Map.of(
                "choices", List.of(Map.of("message", Map.of("content", json))),
                "usage", Map.of("prompt_tokens", promptTokens, "completion_tokens", completionTokens)));
    }

    private McpSchema.CallToolResult toolResult(String text, boolean error) {
        return new McpSchema.CallToolResult(List.of(new McpSchema.TextContent(text)), error, null, null);
    }
}
