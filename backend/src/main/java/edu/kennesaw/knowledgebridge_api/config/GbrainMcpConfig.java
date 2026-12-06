package edu.kennesaw.knowledgebridge_api.config;

import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;

import java.net.http.HttpRequest;
import java.time.Duration;

@Configuration
public class GbrainMcpConfig {

    // Lazy and not initialized here, so the app starts even when gBrain isn't up yet.
    // GbrainMcpService initializes the client on first use.
    @Bean(name = "gbrainMcpClient", destroyMethod = "close")
    @Lazy
    public McpSyncClient gbrainMcpClient(
            @Value("${gbrain.base-url:http://localhost:8787}")
            String baseUrl,

            @Value("${GBRAIN_TOKEN:}")
            String token
    ) {
        HttpRequest.Builder requestBuilder = HttpRequest.newBuilder();

        if (token != null && !token.isBlank()) {
            requestBuilder.header("Authorization", "Bearer " + token);
        }

        HttpClientStreamableHttpTransport transport =
                HttpClientStreamableHttpTransport.builder(baseUrl)
                        .endpoint("/mcp")
                        .requestBuilder(requestBuilder)
                        .build();

        return McpClient.sync(transport)
                .requestTimeout(Duration.ofMinutes(10))
                .build();
    }
}
