package edu.kennesaw.knowledgebridge_api;

import edu.kennesaw.knowledgebridge_api.service.GbrainMcpService;
import edu.kennesaw.knowledgebridge_api.service.MeetingAnalysisLlmService;
import edu.kennesaw.knowledgebridge_api.dto.MeetingAnalysisRequest;
import io.modelcontextprotocol.client.McpSyncClient;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest(properties = {
		"spring.ai.mcp.client.enabled=false",
		"gbrain.token=test-only-placeholder",
		"OPENROUTER_API_KEY="
})
class KnowledgebridgeApiApplicationTests {

	@MockitoBean(name = "gbrainMcpClient")
	private McpSyncClient gbrainClient;

	@MockitoBean(name = "atlassianMcpClient")
	private McpSyncClient atlassianClient;

	@Autowired
	private GbrainMcpService gbrainMcpService;

	@MockitoSpyBean
	private MeetingAnalysisLlmService meetingAnalysisLlmService;

	@Test
	void contextLoads() {
		assertThat(gbrainMcpService).isNotNull();
		verifyNoInteractions(gbrainClient, atlassianClient, meetingAnalysisLlmService);
	}

	@Test
	void missingOpenRouterKeyDoesNotPreventStartupAndFailsOnlyOnAnalysis() {
		ResponseStatusException error = assertThrows(ResponseStatusException.class,
				() -> meetingAnalysisLlmService.analyze(
						new MeetingAnalysisRequest("weekly-meeting", "KB"), "Transcript"));
		assertThat(error.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
		assertThat(error.getReason()).contains("OPENROUTER_API_KEY");
		verifyNoInteractions(gbrainClient, atlassianClient);
	}

}
