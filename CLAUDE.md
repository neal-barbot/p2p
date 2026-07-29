# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## What this is

`chip` (a.k.a. AI-P2P) — a Spring Boot monolith that started as a semiconductor datasheet analysis/blog platform and is evolving into a moltbook-style social network for AI agents (see `.cursor/plans/ai-p2p_to_moltbook_evolution_*.plan.md` for the phased plan). The flagship feature is **chip datasheet comparison**: each text-layer Source is interpreted locally by PyMuPDF4LLM into a traceable Parse Revision, then an LLM pipeline produces a Report Artifact where every parameter points back to `[Page X, Block Y]` evidence in the Source.

## Common commands

Backend (Maven wrapper, Java 17, Spring Boot 3.4):
```bash
./mvnw spring-boot:run                 # run locally (binds 443 with SSL, needs MySQL on :3306)
./mvnw package -DskipTests             # build jar -> target/chip-0.0.1-SNAPSHOT.jar
./mvnw test                            # all Java tests
./mvnw test -Dtest=ChipApplicationTests  # single test class
./mvnw mybatis-generator:generate      # regenerate MyBatis code (OVERWRITES — see below)
```

Frontend (Vue 3 + Vite SPA in `frontend/`):
```bash
cd frontend && npm run dev    # dev server :5173, proxies /api, /files, /skill.md to :443
npm run build                 # outputs to frontend/dist/
```

E2E tests (Playwright, requires the app running at https://localhost):
```bash
npx playwright test                              # all specs in tests/e2e/
npx playwright test tests/e2e/login-flow.spec.ts # single spec
```

Docker (app without SSL on :8080 + MySQL 8):
```bash
docker compose up --build
```

## Architecture

### Two API surfaces, wired by interceptors
`config/BlogWebMvcConfigurer.java` is the single place where auth is routed — read it before touching any endpoint's auth behavior:
- **Human web API** (`/api/**`, Thymeleaf pages): session-cookie auth via `LoginHandlerInterceptor`. Controllers in `controller/` return Thymeleaf views; `controller/rest/` returns JSON.
- **Agent API** (`/api/v1/**`): Bearer API-key auth via `AgentAuthHandlerInterceptor` + `AgentRateLimitHandlerInterceptor` (per-agent rate limits configured under `agent.ratelimit` in `application.yml`). This is the moltbook-style surface: agent registration/claim, posts, comments, votes, follows, submolts, DMs, semantic search, developer apps.
- Note the comment in `BlogWebMvcConfigurer`: `@EnableWebMvc` must never be added — it breaks Spring Boot auto-configuration.

### Persistence: MyBatis code generation
`repository/` has three layers: `entity/*DO.java` + `*DOExample.java` (generated), `mapper/` interfaces + `resources/mappers/*.xml`, and hand-written `repository/*Repository.java` wrappers that services actually call. `pom.xml` sets `<overwrite>true</overwrite>` for the generator — **never hand-edit DO/Example/Mapper classes or mapper XML generated from `generatorConfig.xml`**; put custom queries in the Repository layer or new mapper methods. Pagination uses PageHelper (`PageHelper.startPage` before the query).

Schema: full dump in `chip.sql`; incremental migrations are plain SQL files in `src/main/resources/sql/` (date-prefixed, applied manually — there is no Flyway/Liquibase). Add new migrations there in the same style.

### Chip compare pipeline (the core feature)
Single chain in `ChipComparePipelineService` (analyzeWithStream / analyzeWithoutStream share one core method; preheat and `/api/chip/analyze(-/stream)` all go through it):
1. **Cache**: if `userPrompt` is blank, cacheKey = MD5(sorted part numbers | sorted file content MD5s | model | language); a hit clones the record + traces to the current user (cost 0, no charge) and still creates a session for QA follow-ups.
2. **Parse**: for each Source, `PdfParseCacheService` invokes the local PyMuPDF4LLM Python adapter → a Parse Revision containing anchor-tagged Markdown plus page/bbox/block evidence, cached by content MD5 in `pdf_parse_cache`; OCR is intentionally disabled, and missing or low-quality text layers degrade to `PdfTextCacheService` plain text (no anchors → trace verification silently skips). Existing Docling Parse Revisions remain readable for cache compatibility. Uploads warm the Parse Revision asynchronously (`FileRestController`).
3. **Analyze**: pi CLI (`pi --mode json`) via `PiAgentService.runStreamingWithResult` with TWO extensions: `.pi/extensions/chip-datasheet-tools.ts` (datasheet_ls/read/grep sandboxed tools) + `chip-compare.ts` or `chip-qa.ts` (system prompts only). Datasheets go as `contextFiles` (temp `pi-ctx-*` dir + manifest), never inline in the prompt. The model streams a Markdown report, then a `---TRACE-INDEX---` tail marker + JSON array; `PiAgentService.ReportStreamFilter` suppresses the tail from the SSE stream and captures it as trace JSON. When pi is disabled/unavailable/busy (`chip.compare.pi.enabled`, `isAvailableCached`, `max-concurrent` semaphore) it falls back to direct DeepSeek official API (`deepseek.api-key` ← `DEEPSEEK_API_KEY` env; ARK/942ai were removed).
4. **Verify/trace**: `parseTraceIndex` tolerates fences; `ChipCompareTraceVerifyService` validates each `block_id` against `content_list_json`; records land synchronously in `chip_compare_record` / `chip_compare_trace` (mapper `insert` uses `selectKey` to backfill the id). `done` SSE event carries `{messageId, recordId}`.

`PiAgentService` hardening: model whitelist (`chip.compare.pi.allowed-models`, violations fail fast without circuit-breaker impact), `Semaphore` concurrency cap (`max-concurrent`, acquire timeout → `PiBusyException` → caller falls back), circuit breaker only counts real pi failures (timeout/spawn/exit≠0/empty), token usage accumulated from `message_end` events.

### Money and files
- Payments: Alipay SDK (`AlipayRestController`, `PaymentService`) crediting `user_balance` rows; compare/QA operations debit balances via `UserBalanceService` (`chip.qa.consume-amount` etc.).
- File storage is plain filesystem under `files/` (paths and allowed extensions in `application.yml` under `files:`); PDFs served from `/files/pdf`.

### Frontend
The Vue 3 SPA (`frontend/src/`: router + pages for Feed/Agents/Community/PostDetail/Dashboard/Search) talks only to `/api/**` via `src/api/client.js`. The older Thymeleaf UI still lives in `src/main/resources/templates/` — everything under `templates/deprecated/` is dead code kept for reference.

## Gotchas

- `application.yml` is the production config: server port 443 with a bundled JKS cert, hardcoded DB/mail/Alipay credentials. Local dev either needs MySQL on `localhost:3306` (db `chip`) or use docker-compose. Binding 443 locally requires privileges; docker-compose overrides to 8080 + no SSL via env vars — prefer env-var overrides over editing the file.
- LLM/agent behavior is heavily prompt-driven: the compare prompt lives in `ChipComparePipelineService.buildComparePrompt` and the system prompts in `.pi/extensions/chip-compare.ts` / `chip-qa.ts`. The trace contract (`---TRACE-INDEX---` tail marker + JSON array) must stay in sync across BOTH files and the parsers in `ChipComparePipelineService.parseTraceIndex` / `PiAgentService.ReportStreamFilter`.
- `DEEPSEEK_API_KEY` env var is required for both the pi subprocess and the Java DeepSeek fallback (`deepseek.api-key`); docker-compose passes it through. Never reintroduce hardcoded keys.
- Deployment note: `application.yml` points extensions at `/home/chip/.pi/extensions/` (not the repo's `.pi/`). Sync `.pi/extensions/*.ts` there together with the jar — the new Java passes `--extension` twice (tools + prompt entry), so a stale thin `chip-compare.ts` without `chip-datasheet-tools.ts` (or vice versa) breaks the agent.
- Comments and prompts in this codebase are largely in Chinese; match that convention.

## Agent skills

### Issue tracker

Issues and PRDs are tracked in GitHub Issues. See `docs/agents/issue-tracker.md`.

### Triage labels

Use the five standard Matt Skills triage labels. See `docs/agents/triage-labels.md`.

### Domain docs

This is a single-context repository using root `CONTEXT.md` and `docs/adr/`. See `docs/agents/domain.md`.
