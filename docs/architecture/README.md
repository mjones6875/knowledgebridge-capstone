# How KnowledgeBridge Works

A guide to what the code does and how the pieces fit together. For running it, see the
[README](../../README.md) and the [demo checklist](../operations/demo-checklist.md).

## The big picture

KnowledgeBridge lets people add company documents and ask questions about them in plain
language. Answers cite the source document, and when the documents don't cover a question,
the app says so instead of guessing.

The app is five services that run together with Docker Compose, plus the React frontend.

```mermaid
flowchart LR
    user(["User in a browser"])

    subgraph local["Runs on your machine"]
        ui["Frontend<br/>React, port 3000"]

        subgraph compose["Docker Compose"]
            api["Backend API<br/>Spring Boot, Java 21<br/>port 8080"]
            gbrain["gBrain<br/>knowledge engine<br/>port 7333"]
            gdb[("gBrain database<br/>PostgreSQL + pgvector")]
            appdb[("App database<br/>PostgreSQL + pgvector<br/>reserved, not used yet")]
            tx["Transcription<br/>Python, Whisper<br/>port 8090"]
        end
    end

    openrouter(["OpenRouter<br/>AI models"])

    user --> ui
    ui -- "REST / JSON" --> api
    api -- "MCP over HTTP" --> gbrain
    api -- "audio and video files" --> tx
    api -.-> appdb
    gbrain --> gdb
    gbrain -- "HTTPS" --> openrouter
```

| Piece | What it does | Where the code is |
|---|---|---|
| **Frontend** | The screens people use: ask questions, add documents, see usage and cost | `frontend/` |
| **Backend API** | The single entry point for the frontend. Checks requests, talks to gBrain and transcription, tracks cost | `backend/` |
| **gBrain** | The knowledge engine. Stores documents, splits them into chunks, turns them into vectors, searches them, and writes cited answers | `gbrain/` (Docker build of the open-source gBrain, pinned to v0.48.5.0) |
| **gBrain database** | Where gBrain keeps documents, chunks and their vectors | Image `pgvector/pgvector:pg16` |
| **App database** | Reserved for our own app data later (accounts, caching, usage history). Nothing uses it yet | Image `pgvector/pgvector:pg16` |
| **Transcription** | Turns audio and video into text with timestamps | `transcription-service/` |
| **OpenRouter** | Outside service that runs the AI models. Only gBrain talks to it | Not in this repo |

The browser only ever talks to the backend. gBrain, the databases, and the AI key all stay
behind it.

## AI models

| Job | Model | Why |
|---|---|---|
| Turning text into vectors (embeddings), for search by meaning | `openai/text-embedding-3-small` at 1024 dimensions, through OpenRouter | Cheap, and good at matching meaning ("vacation days" finds "paid time off") |
| Writing answers | `anthropic/claude-haiku-4.5`, through OpenRouter | Fast and low cost |

gBrain makes all AI calls. The backend never needs the AI key. Changing the embedding model or
its size means re-embedding every document, so keep these the same everywhere.

## What happens when someone asks a question

```mermaid
sequenceDiagram
    actor User
    participant UI as Frontend
    participant API as Backend API
    participant GB as gBrain
    participant DB as gBrain database
    participant AI as OpenRouter

    User->>UI: Types "How many vacation days do I get?"
    UI->>API: GET /api/gbrain/answer?question=...
    API->>GB: think tool
    GB->>AI: Turn the question into a vector
    GB->>DB: Find the closest chunks, by meaning and by keywords
    DB-->>GB: Matching chunks from the PTO policy
    GB->>AI: Write an answer using only these chunks
    AI-->>GB: "15 days... [pto-policy]"
    GB-->>API: Answer, citations, gaps, model, token counts
    API->>API: Record tokens and estimated cost
    API-->>UI: AnswerResponse
    UI-->>User: Answer with a link to the source
```

If the documents don't cover the question, gBrain returns an answer that says so, plus a list of
**gaps** describing what's missing, instead of making something up.

**Search** (`/api/gbrain/search`) works the same way up to finding the chunks, but returns the
ranked matches without asking the AI to write an answer, so it costs almost nothing.

## What happens when someone adds a document

```mermaid
flowchart TD
    text["Paste text<br/>POST /ingest/text"] --> page
    file["Upload .txt or .md<br/>POST /ingest/file"] --> page
    media["Upload audio or video<br/>POST /ingest/media"] --> tx["Transcription service<br/>speech to text"]
    tx --> md["Backend turns the transcript<br/>into a Markdown page<br/>with timestamps"]
    md --> page

    page["Backend sends the page to gBrain<br/>put_page tool"] --> store["gBrain stores it,<br/>splits it into chunks,<br/>and creates vectors"]
    store --> ready["Searchable and<br/>ready for questions"]
```

Every document becomes a **page** with a **slug**, a short ID like `pto-policy`. Answers cite
pages by their slug. Sending a page with a slug that already exists replaces it.

## Backend API reference

All routes start with `http://localhost:8080`. The interactive docs are at
`/swagger-ui/index.html`.

| Method and route | What it does | gBrain tool used |
|---|---|---|
| `GET /api/gbrain/answer?question=` | Writes a cited answer | `think` |
| `GET /api/gbrain/search?query=` | Returns ranked matching chunks | `query` |
| `POST /api/gbrain/ingest/text` | Adds a page from JSON: `title`, `slug`, `content` | `put_page` |
| `POST /api/gbrain/ingest/file` | Adds a page from an uploaded `.txt` or `.md` file | `put_page` |
| `POST /api/gbrain/ingest/media` | Transcribes audio or video, then adds it as a page | `put_page` |
| `POST /api/gbrain/media/transcribe` | Transcribes audio or video without saving it | none |
| `GET /api/gbrain/pages` | Lists stored pages | `list_pages` |
| `GET /api/gbrain/pages/{slug}` | Gets one page | `get_page` |
| `DELETE /api/gbrain/pages/{slug}` | Deletes a page | `delete_page` |
| `GET /api/gbrain/cost/summary` | Token usage and estimated cost so far | none |
| `GET /api/gbrain/tools` | Lists gBrain's available tools (for debugging) | none |
| `GET /actuator/health` | Is the backend running | none |

The `-raw` routes (`/query-raw`, `/answer-raw`) return gBrain's unprocessed response, for debugging.

## Backend code guide

Package: `backend/src/main/java/edu/kennesaw/knowledgebridge_api/`

| Folder | What's in it |
|---|---|
| `controller/` | The REST routes above. `GbrainController` handles questions, search, ingestion and pages; `MediaController` handles audio and video; `CostDashboardController` serves the cost summary |
| `service/` | The real work. `GbrainMcpService` calls gBrain's tools and turns its replies into clean responses. `MediaIngestionService` runs transcription, then builds the Markdown page. `CostTrackingService` adds up tokens and estimated cost. `TranscriptionClient` calls the transcription service |
| `config/` | Wiring. `GbrainMcpConfig` creates the connection to gBrain using `GBRAIN_TOKEN`; `OpenApiConfig` sets up the Swagger docs |
| `dto/` | The shapes of requests and responses, like `AnswerResponse` and `SearchResponse` |
| `client/` | `GbrainClient` checks gBrain's `/health` |
| `exception/` | `GbrainUnavailableException`, returned as a 503 when gBrain can't be reached |

The backend talks to gBrain using **MCP** (Model Context Protocol): a standard way to call
"tools" on a service. Each gBrain feature, like `think` or `put_page`, is one tool.

## Frontend code guide

| File | What it does |
|---|---|
| `src/App.js` | The main app: switches between screens and holds the chat |
| `src/components/Sidebar.js` | Left menu: **Ask AI**, **Knowledge Ingestion**, **Usage & Cost** |
| `src/components/CostDashboard.js` | The usage and cost screen |
| `src/components/Login.js` | Demo login screen. It checks credentials in the browser only; real accounts and roles are still to come (issue #15) |
| `src/api/knowledgeBridgeApi.js` | Every call to the backend lives here |

In development, `npm start` forwards API calls to `http://localhost:8080`.

## Transcription service

`transcription-service/app.py` is a small Python web service:

- `POST /transcribe` takes an `.mp3`, `.wav`, `.m4a`, `.mp4`, `.mov` or `.webm` file and returns
  the text plus timestamped segments
- `GET /health` reports that it's up

It uses the Whisper `base.en` model on the CPU, handles one file at a time, and has the model
built into its image so it starts without internet access.

## Settings

All settings come from `.env` (copy `.env.example`). Never commit `.env`.

| Setting | Used by | What it is |
|---|---|---|
| `OPENROUTER_API_KEY` | gBrain | Your AI key. Without it, search falls back to keywords and answers don't work |
| `GBRAIN_TOKEN` | Backend | Lets the backend call gBrain. Created with `gbrain auth create` (see the README) |
| `GBRAIN_BASE_URL` | Backend | Where gBrain is. Defaults to the gBrain container |
| `TRANSCRIPTION_BASE_URL` | Backend | Where transcription is. Defaults to the transcription container |
| `POSTGRES_*`, `GBRAIN_POSTGRES_PASSWORD` | Databases | Local database settings |
| `KB_VERSION` | Docker Compose | Which published image version to run. Defaults to `latest` |

## How changes get tested and shipped

```mermaid
flowchart LR
    push["Push to any branch<br/>or open a pull request"] --> ci

    subgraph ci["CI: GitHub Actions"]
        be["Backend<br/>build and tests"]
        fe["Frontend<br/>production build"]
        stack["Full stack<br/>start all containers,<br/>smoke test, real audio clip,<br/>backup and restore"]
    end

    ci --> review["Review"] --> merge["Merge to main"]
    merge --> publish["Publish images<br/>to GitHub's registry"]
    publish --> run["Anyone runs<br/>docker compose pull<br/>docker compose up -d"]

    bot["Dependabot<br/>weekly update PRs"] --> ci
```

Workflows are in `.github/workflows/`: `ci.yml` (testing) and `publish.yml` (images).

## Where data lives

| Data | Stored in | Survives a restart? |
|---|---|---|
| Documents, chunks, vectors | gBrain database (Docker volume) | Yes |
| gBrain's copy of each page as Markdown | `gbrain_data` volume | Yes |
| gBrain access tokens | gBrain database | Yes |
| Cost and usage numbers | Backend memory | No, they reset when the backend restarts |

`docker compose down` keeps the volumes. `docker compose down -v` deletes them. See the
[backup and recovery guide](../operations/backup-and-recovery.md) to save data first.

## Known limitations

- **No real accounts yet.** The login screen is a demo; admin and user roles are planned (#15).
- **Cost numbers are estimates** and reset when the backend restarts.
- **File upload** accepts `.txt` and `.md` only. PDF and Word are planned.
- **The app database** is set up but not used yet.
- **The backend needs gBrain running at startup** until the fix in #42 merges (issue #25). Docker
  Compose handles this by starting gBrain first.
