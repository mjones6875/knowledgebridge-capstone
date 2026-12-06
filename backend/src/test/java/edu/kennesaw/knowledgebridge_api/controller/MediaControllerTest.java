package edu.kennesaw.knowledgebridge_api.controller;

import edu.kennesaw.knowledgebridge_api.dto.MeetingAnalysisRequest;
import edu.kennesaw.knowledgebridge_api.dto.MeetingAnalysisResponse;
import edu.kennesaw.knowledgebridge_api.service.GbrainMcpService;
import edu.kennesaw.knowledgebridge_api.service.MediaIngestionService;
import edu.kennesaw.knowledgebridge_api.service.TranscriptionClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class MediaControllerTest {

    private final TranscriptionClient transcription = mock(TranscriptionClient.class);
    private final MediaIngestionService ingestion = mock(MediaIngestionService.class);
    private final GbrainMcpService gbrain = mock(GbrainMcpService.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new MediaController(transcription, ingestion, gbrain)).build();
    }

    @Test
    void routesAnalysisAndReturnsOnlyStructuredResponse() throws Exception {
        var request = new MeetingAnalysisRequest("weekly-meeting", "KB");
        when(gbrain.analyzeMeeting(request)).thenReturn(new MeetingAnalysisResponse(
                "weekly-meeting", "KB", "No requirements were discussed.",
                List.of(), List.of(), List.of(), List.of(),
                new MeetingAnalysisResponse.JiraRecommendation(false, "NONE", "No Jira work discussed.")));

        mvc.perform(post("/api/gbrain/media/analyze-meeting")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"meetingSlug\":\"weekly-meeting\",\"projectKey\":\"KB\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.meetingSlug").value("weekly-meeting"))
                .andExpect(jsonPath("$.projectKey").value("KB"))
                .andExpect(jsonPath("$.requirementCandidates").isEmpty())
                .andExpect(jsonPath("$.jiraRecommendation.recommended").value(false))
                .andExpect(jsonPath("$.content").doesNotExist())
                .andExpect(jsonPath("$.answer").doesNotExist());
        verify(gbrain).analyzeMeeting(request);
        verifyNoInteractions(transcription, ingestion);
    }

    @Test
    void returnsMeaningfulProblemDetailForValidationFailure() throws Exception {
        when(gbrain.analyzeMeeting(any())).thenThrow(new ResponseStatusException(
                HttpStatus.BAD_REQUEST, "Invalid meeting analysis request: meetingSlug must not be blank"));
        mvc.perform(post("/api/gbrain/media/analyze-meeting")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"meetingSlug\":\"\",\"projectKey\":\"KB\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value(
                        "Invalid meeting analysis request: meetingSlug must not be blank"));
    }

    @Test
    void returnsClearUpstreamParsingError() throws Exception {
        when(gbrain.analyzeMeeting(any())).thenThrow(new ResponseStatusException(
                HttpStatus.BAD_GATEWAY, "gBrain meeting analysis did not contain valid JSON"));
        mvc.perform(post("/api/gbrain/media/analyze-meeting")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"meetingSlug\":\"weekly-meeting\",\"projectKey\":\"KB\"}"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.detail").value("gBrain meeting analysis did not contain valid JSON"));
    }

    @Test
    void returnsClearSizeLimitError() throws Exception {
        String detail = "Meeting transcript exceeds the Phase 1 limit of 100000 characters "
                + "(received 100001); chunking is not supported";
        when(gbrain.analyzeMeeting(any())).thenThrow(
                new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, detail));
        mvc.perform(post("/api/gbrain/media/analyze-meeting")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"meetingSlug\":\"weekly-meeting\",\"projectKey\":\"KB\"}"))
                .andExpect(status().is(413))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value(detail));
        verifyNoInteractions(transcription, ingestion);
    }

    @Test
    void rejectsMissingOrMalformedRequestBody() throws Exception {
        mvc.perform(post("/api/gbrain/media/analyze-meeting")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/gbrain/media/analyze-meeting")
                        .contentType(MediaType.APPLICATION_JSON).content("not JSON"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(gbrain);
    }

    @Test
    void preservesExistingMediaRoutes() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "meeting.wav", "audio/wav", new byte[]{1, 2, 3});
        mvc.perform(multipart("/api/gbrain/media/transcribe").file(file)).andExpect(status().isOk());
        mvc.perform(multipart("/api/gbrain/ingest/media").file(file)).andExpect(status().isOk());
        verify(transcription).transcribe(file);
        verify(ingestion).ingest(file, null, null, List.of());
        verifyNoInteractions(gbrain);
    }
}
