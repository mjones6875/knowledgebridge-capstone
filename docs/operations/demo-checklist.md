# Demo Checklist

How to bring KnowledgeBridge up from scratch on one machine and confirm it works before a demo.
These are the exact steps from the dry run on November 29, 2026. The backend side takes about
five minutes; the first frontend install takes a few more.

## What you need

- Docker Desktop, running, with at least 4GB of memory (Settings, Resources)
- Node.js and npm, for the frontend
- Git
- Your own OpenRouter API key with credits. Create one at openrouter.ai/settings/keys and set a
  credit limit. OpenRouter only shows a key once, so save it somewhere private.

## 1. Get the code and settings

```bash
git clone https://github.com/mjones6875/knowledgebridge-capstone.git
cd knowledgebridge-capstone
cp .env.example .env
```

Open `.env` and paste your key after `OPENROUTER_API_KEY=`. Never commit `.env`.

## 2. Download the prebuilt images

```bash
docker compose pull
```

About 30 seconds on a good connection. No build needed.

## 3. Start gBrain and create the backend's token

```bash
docker compose up -d gbrain-postgres gbrain
```

Wait until gBrain is healthy (about 20 seconds):

```bash
docker compose ps
```

`knowledgebridge-gbrain` should show `(healthy)`. Then create the token:

```bash
docker compose exec gbrain gbrain auth create knowledgebridge-api --scopes read,write
```

Copy the `gbrain_...` value into `.env` as `GBRAIN_TOKEN`.

Check the gBrain log shows the right models:

```bash
docker compose logs gbrain | grep -E "Embedding provider|models"
```

You should see OpenRouter `text-embedding-3-small` at 1024 dimensions, and Claude Haiku 4.5 for
chat and think.

## 4. Start everything else

```bash
docker compose up -d
docker compose ps
```

All five containers should be up, with gBrain and both databases `(healthy)`.

## 5. Run the smoke test

```bash
bash scripts/smoke-test.sh
```

It ends with `Smoke test passed`. This checks backend health, the gBrain connection, ingesting a
page, listing it, and finding it with search.

## 6. Check answers by hand

These need your OpenRouter key, so CI doesn't cover them. Ingest a test policy:

```bash
curl -X POST http://localhost:8080/api/gbrain/ingest/text -H "Content-Type: application/json" \
  -d '{"title":"PTO Policy","slug":"pto-policy","content":"Employees receive 15 days of paid time off per year. Requests go to your manager two weeks in advance. Unused days roll over, up to 5 days."}'
```

Then check each of these:

| Check | Command | Expected |
|---|---|---|
| Search by meaning | `curl "http://localhost:8080/api/gbrain/search?query=vacation%20days"` | Finds `pto-policy`, though it never says "vacation" |
| Cited answer | `curl "http://localhost:8080/api/gbrain/answer?question=How%20many%20vacation%20days%20do%20I%20get%3F"` | 15 days, citing `[pto-policy]` |
| Not in the documents | `curl "http://localhost:8080/api/gbrain/answer?question=What%20is%20the%20dress%20code%3F"` | Says it has no information, lists the gap, doesn't make anything up |
| Cost dashboard | `curl http://localhost:8080/api/gbrain/cost/summary` | Shows the requests and an estimated cost |

## 7. Start the frontend

```bash
cd frontend
npm install
npm start
```

Open http://localhost:3000 and walk through the demo path:

1. Admin Ingestion: add a document, and confirm it appears under Previously Ingested
2. Q&A Workspace: ask about it in different words, and open the cited source
3. Ask something it doesn't know, and confirm it says so
4. Cost Dashboard: confirm the requests show up

## Useful addresses

| Service | Address |
|---|---|
| Frontend | http://localhost:3000 |
| Backend health | http://localhost:8080/actuator/health |
| API docs (Swagger) | http://localhost:8080/swagger-ui/index.html |
| gBrain health | http://localhost:7333/health |

## If something goes wrong

| Problem | Fix |
|---|---|
| Ingest or answers fail with "insufficient credits" | Add credits to the OpenRouter account |
| Backend returns 401 from gBrain | The token doesn't match this gBrain. Create a new one (step 3) and restart the backend: `docker compose up -d backend` |
| A container keeps restarting | `docker compose logs <name> --tail=50` shows why |
| Want a completely fresh start | `docker compose down -v`, then start again from step 3. This deletes all ingested data |

## After the demo

```bash
docker compose down
```

Add `-v` only if you want to delete the data too. Take a backup first if you want to keep it
(see `backup-and-recovery.md`).
