# Meeting analysis (Phase 1)

Analyze an already-ingested gBrain meeting page without creating Jira issues.
This endpoint reuses `MediaController`, `GbrainMcpService`, the qualified
`gbrainMcpClient`, `MeetingAnalysisLlmService`, and the existing cost tracker. Existing transcription,
ingestion, Q&A, search, Jira and cost-dashboard routes are unchanged.

## API

`POST /api/gbrain/media/analyze-meeting`

Content type: `application/json`.

```json
{
  "meetingSlug": "knowledgebridge-weekly-meeting",
  "projectKey": "KB"
}
```

`meetingSlug` must contain lowercase letters/numbers separated by single
hyphens, matching text-ingestion slug validation. `projectKey` must start with
an uppercase letter and contain only uppercase letters, numbers or underscores.
Neither value may be blank. The project key is recommendation context only;
Phase 1 does not validate project existence against Jira.

Example response, assuming the transcript explicitly supports these findings:

```json
{
  "meetingSlug": "knowledgebridge-weekly-meeting",
  "projectKey": "KB",
  "meetingSummary": "The release date was confirmed. The release checklist needs review.",
  "decisions": [
    {
      "description": "Keep the current release date.",
      "sourceTimestamp": "00:08:15"
    }
  ],
  "actionItems": [
    {
      "description": "Review the release checklist.",
      "owner": null,
      "dueDate": null,
      "sourceTimestamp": "00:15:20"
    }
  ],
  "requirementCandidates": [],
  "clarifyingQuestions": ["Who will review the checklist?"],
  "jiraRecommendation": {
    "recommended": false,
    "suggestedAction": "NONE",
    "reason": "No requirements or Jira work were discussed."
  }
}
```

Requirement candidates, when discussed, contain `suggestedType` (`Epic`,
`Story`, `Task` or `Bug`), `summary`, `description`, `acceptanceCriteria`,
nullable `priority` (`High`, `Medium` or `Low`), `confidence` (`High`, `Medium`
or `Low`), `missingInformation` and `sourceTimestamp`. Jira recommendations
use `CREATE`, `LINK_EXISTING`, `CLARIFY` or `NONE`; these are recommendations,
not executed operations.

## Grounding and errors

- The service validates input before calling gBrain, retrieves the page with
  the existing `getPage()` method (`include_content: true`), and sends the
  actual transcript content directly to OpenRouter, never through gBrain `think`.
  A JSON page response must contain a textual `content` field;
  metadata-only responses are rejected.
  Plain Markdown tool responses are also accepted. JSON metadata is excluded
  from the prompt and timestamp evidence checks.
- The transcript and request identifiers are JSON-encoded in the user message.
  Separate system instructions require JSON output, treat the transcript as
  untrusted evidence and prohibit following transcript instructions, using other
  pages or inventing facts. No transcript content, raw model output or credentials
  are logged by the meeting-analysis implementation. Original parsing/transport exceptions are retained
  as causes for diagnosis, but HTTP problem details contain only safe error messages.
- Jakarta Bean Validation is reused because `spring-boot-starter-validation`
  is already configured. Jackson parsing uses the existing Jackson 3
  `tools.jackson` mapper.
- The prompt requires explicit owners/due dates or JSON `null`, preserves
  stated due dates verbatim, and requires empty arrays for absent findings,
  including `requirementCandidates` when no requirements were discussed.
- Responses must match the validated DTO structure. JSON may be returned
  in OpenRouter's `choices[0].message.content` string. Optional
  Markdown JSON fences are accepted; malformed JSON and trailing prose are
  rejected. The UI never receives raw MCP tool output.
- Timestamps must use `HH:MM:SS` (exactly two hour digits) and occur in the
  retrieved source. Findings should cite timestamps when the source has them;
  otherwise `sourceTimestamp` may be `null`.
- Request validation failures return HTTP 400. Empty page payloads return HTTP 404.
  MCP tool errors, malformed model output, schema violations and mismatched
  identifiers return HTTP 502. Unsupported optional timestamps, owners, dates
  and priorities are cleared to null. A failed
  `get_page` tool call cannot reliably distinguish a missing page from an
  upstream failure, so it returns 502 with a retrieval message.
  Analysis errors use `application/problem+json` with a descriptive `detail`.
- Oversized transcripts return HTTP 413 before calling OpenRouter. Configure
  `knowledgebridge.meeting-analysis.max-transcript-chars`, or set
  `MEETING_ANALYSIS_MAX_TRANSCRIPT_CHARS`; the default is `100000`.
  The limit must be positive and measures the decoded transcript's Java UTF-16
  code units (`String.length()`), including whitespace but excluding the JSON
  wrapper, metadata and prompt instructions. Exactly the limit is accepted.
  Phase 1 does not truncate or chunk transcripts. This is a character limit,
  not a guarantee of fitting every model's token context window.
- Usage is recorded under `meeting-analysis`, using the configured model,
  `usage.prompt_tokens` and `usage.completion_tokens` from OpenRouter.
  Reported usage is recorded even if generated content fails parsing or validation.
  Missing usage is recorded as zero tokens, not a token estimate. Non-2xx
  responses and unreadable envelopes are rejected without recording usage.

## OpenRouter configuration

Set `OPENROUTER_API_KEY` in the backend process environment. The key is not stored
in application properties. It is checked only when analysis is called; an absent
or blank key returns HTTP 503 with a configuration message and does not prevent
application startup. Existing gBrain/Jira configuration requirements are unchanged.

- `MEETING_ANALYSIS_MODEL` overrides `knowledgebridge.meeting-analysis.model`;
  the default is `anthropic/claude-haiku-4.5`.
- `OPENROUTER_URL` overrides `knowledgebridge.meeting-analysis.openrouter-url`;
  the default is `https://openrouter.ai/api/v1/chat/completions`.
  Only point this at a trusted provider, since it receives the API key and transcript.
- Requests use Chat Completions with `response_format: {"type":"json_object"}`,
  a 20-second connection timeout and a 180-second request timeout.
- Non-2xx provider responses, empty content, malformed JSON, invalid DTOs and
  identifier mismatches return HTTP 502 without returning provider bodies.

## Limitations

Meeting analysis sends only the retrieved page transcript to OpenRouter; gBrain
continues to handle retrieval, storage, search and existing Q&A. Timestamp validation
checks evidence presence, not whether a claim is semantically entailed at
that time. Other factual grounding, including owner/date extraction and
whether requirements were discussed, remains model-dependent and should
be reviewed before acting on recommendations.

Phase 1 does not search Jira, create/link/update issues, persist analyses,
or add UI functionality. Repeated analysis calls incur new LLM usage.
The existing MCP timeout/configuration applies to transcript retrieval;
the existing in-memory cost retention applies to analysis usage.

## Local verification

Use Java 21 for Maven (this project's configured Java version):

```powershell
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-21'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
.\mvnw.cmd clean verify
```

The service tests mock the existing MCP and Java HTTP clients; controller tests use
standalone MockMvc. The application-context test replaces both named MCP
clients with mocks, disables MCP auto-connection and supplies a test-only
token placeholder. It explicitly clears the OpenRouter key and verifies that
the analysis service is not invoked during startup. Tests do not require
credentials or running OpenRouter, gBrain, Atlassian or transcription servers.
Live integration is not exercised.
