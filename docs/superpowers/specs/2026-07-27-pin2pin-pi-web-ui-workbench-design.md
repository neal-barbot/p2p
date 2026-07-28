# Pin2Pin Pi Web UI Workbench Design

Date: 2026-07-27

Status: Approved for implementation planning

## Summary

Replace the active Pin2Pin Thymeleaf/jQuery interface with a dedicated Vite + Lit application built on `@mariozechner/pi-web-ui`. Keep Spring Boot as the authority for authentication, billing, source ownership, PDF parsing, conversations, and reports.

The new interface is a chat-first Pi workbench:

- a narrow source rail on the left;
- the Pi conversation in the center;
- a right-side Artifact panel for PDF preview, parsed evidence, citations, and comparison reports.

P2P-specific adapters isolate Pi Web UI from the existing Spring contracts. A thin `/api/pin2pin/v2/**` facade provides stable source IDs, parse revisions, structured report artifacts, and idempotent stream requests without replacing the underlying business services.

## Context

The current `/chip/compare` route is a 262-line Thymeleaf page backed by a 1,200+ line jQuery controller and a 2,700+ line stylesheet. It manages upload, selection, streaming, Markdown repair, report rendering, history, and publishing through direct DOM mutation.

Three content paths currently diverge:

- Markdown preview reads the pdfplumber cache;
- comparison prefers pdfplumber and can degrade to PDFBox text;
- question answering reads PDFBox text directly.

The browser only includes sources whose DOM status is `ready`, while backend degradation can still produce usable text. Markdown output is preprocessed with heuristic regular expressions and fully reparsed during streaming.

The redesign treats these as data-contract and state-boundary problems, not only visual defects.

## Goals

1. Build a production Pin2Pin interface from real Pi Web UI components.
2. Make the server-side Parse Revision the only evidence source for preview metadata, questions, comparisons, and citations.
3. Represent every uploaded datasheet as a user-owned Source with a stable ID.
4. Render ordinary answers with standard Markdown and comparison reports as structured Artifacts.
5. Preserve current authentication, billing, quotas, and Spring business services.
6. Support safe staged rollout with the old interface available as a fallback.
7. Restore a Workspace with its Sources, conversation, tool trace, and Report Artifacts after reload.

## Non-goals

The first implementation phase will not:

- replace Spring Boot with the Pi remote Agent Runtime;
- use browser-extracted PDF text as grounding evidence;
- put PDF Base64 into conversation messages or session history;
- migrate Pin2Pin into the existing Vue social SPA;
- remove the old `/chip/compare` implementation;
- rebuild blog publishing or advanced Studio editing;
- provide lossless OCR, table, diagram, or formula extraction for every PDF;
- modify Pi Web UI core with P2P-specific business logic.

## Domain language

Canonical terms live in the repository root [CONTEXT.md](../../../CONTEXT.md):

- **Workspace**: user-owned research context containing a conversation, selected sources, and report artifacts.
- **Source**: user-owned datasheet explicitly linked to one or more workspaces.
- **Parse Revision**: canonical machine-readable interpretation used as evidence.
- **Report Artifact**: structured comparison result tied to a workspace, sources, and parse revisions.

## Chosen approach

### Dedicated Lit application

Create a dedicated `pin2pin-ui` Vite + Lit application. It imports `@mariozechner/pi-web-ui` as an actual dependency and compiles to Spring-managed static assets.

The existing Thymeleaf route becomes a minimal mount shell. The separate Vue SPA remains unchanged.

### Adapter boundary

P2P behavior stays behind five narrow modules:

| Module | Responsibility |
| --- | --- |
| `WorkspaceStore` | Aggregate Workspace, Source, conversation, trace, Artifact, and active-panel state |
| `SourceAdapter` | Upload Sources, observe Parse Revision state, retry parsing, link and unlink Sources |
| `P2pAgentAdapter` | Convert Spring SSE events into Pi-compatible conversation and tool-trace events |
| `ReportArtifactAdapter` | Validate and convert structured report events into Artifact view models |
| `SessionAdapter` | Load and persist Workspace snapshots and history |

Pi components do not know P2P database fields, file paths, billing rules, or Spring DTOs. Spring services do not know Lit component state.

### Runtime boundary

The first phase does not copy the Pi Web UI remote example. That example serializes attachment objects differently from the reusable package conversion path and does not currently consume document attachments end to end.

The P2P adapter calls Spring directly and can later be replaced by a Pi remote runtime adapter without changing the workbench components.

## Information architecture

### Desktop

The desktop shell contains:

1. **Source rail**
   - Workspace switcher;
   - linked Source tiles;
   - parse-state indicators;
   - add, remove, retry, and open actions.
2. **Conversation**
   - ordinary user and assistant messages;
   - Pi tool trace;
   - verified citation chips;
   - persistent composer;
   - quota and billing state.
3. **Artifact panel**
   - Report;
   - PDF;
   - Parsed Evidence;
   - Citations.

Opening a Source selects the PDF tab. Generating or selecting a report opens the Report tab. Clicking a citation opens the PDF tab at the referenced page while retaining the active report.

### Mobile

Conversation remains the primary surface. Sources and Artifacts become full-screen drawers. Upload, source selection, questions, report viewing, and citation navigation remain available; the desktop three-column arrangement is not preserved.

## Visual direction

The approved direction is **Warm Editorial**:

- warm paper neutrals instead of pure white;
- deep ink text and muted forest-green state accents;
- editorial research-note hierarchy;
- compact, legible engineering tables;
- restrained borders and shadows;
- no cyan-on-dark AI styling, gradient text, glassmorphism, or generic card grids.

Light surfaces must always use explicit dark text tokens. The design system must pass WCAG AA contrast for normal text and interactive states.

## Source and Parse Revision model

### Source lifecycle

The frontend state machine is:

```text
uploading -> parsing -> ready
                     -> degraded
                     -> failed
```

Definitions:

- `uploading`: bytes are being transferred and no server Source exists yet;
- `parsing`: a Source exists and its current Parse Revision is not terminal;
- `ready`: canonical evidence is available at the expected quality level;
- `degraded`: evidence is usable with explicit limitations;
- `failed`: no usable current Parse Revision exists.

Each state includes a machine code and user-facing explanation. The frontend never infers evidence availability from a checkbox, filename, or DOM class.

### Ownership and reuse

- Every Source belongs to one user or tenant authority.
- A Workspace links zero or more Sources.
- A Source may be explicitly linked to multiple Workspaces.
- Same-content parsing may be deduplicated by content hash.
- Deduplication must not reveal another user's filename, ownership, content, or access.
- Unlinking a Source does not imply immediate physical deletion.
- Data-retention policy controls source file and parse-cache cleanup separately.

### Parse authority

Questions, comparisons, previews of extracted evidence, and citations reference:

```text
sourceId + parseRevisionId
```

PDF.js may render the original PDF for visual preview but never produces authoritative evidence for the Agent.

## API v2 facade

The implementation may initially delegate to existing services, but the browser contract must use stable IDs rather than filenames.

### Workspace snapshot

```http
GET /api/pin2pin/v2/workspaces/{workspaceId}
```

Returns:

```json
{
  "workspace": {
    "id": "ws_123",
    "title": "NS800RT replacement study",
    "sourceIds": ["src_1", "src_2"],
    "activeReportArtifactId": "rpt_9"
  },
  "sources": [],
  "messages": [],
  "reportArtifacts": []
}
```

The real DTO must be versioned and typed; the JSON above documents shape rather than database representation.

### Source upload

```http
POST /api/pin2pin/v2/sources
Content-Type: multipart/form-data
```

Returns a Source immediately after durable upload. Parsing continues asynchronously.

### Source status

```http
GET /api/pin2pin/v2/sources/{sourceId}
```

Returns at least:

```json
{
  "id": "src_1",
  "fileName": "NS800RT7P65.pdf",
  "size": 1234567,
  "status": "degraded",
  "parseRevision": {
    "id": "pr_4",
    "engine": "pdfbox",
    "qualityLevel": "plain_text",
    "hasOcr": false,
    "warnings": ["Tables may have lost column structure"]
  },
  "error": null
}
```

### Workspace source links

```http
PUT    /api/pin2pin/v2/workspaces/{workspaceId}/sources/{sourceId}
DELETE /api/pin2pin/v2/workspaces/{workspaceId}/sources/{sourceId}
```

Both operations enforce server-side Workspace and Source ownership.

### Question stream

```http
POST /api/pin2pin/v2/workspaces/{workspaceId}/messages/stream
```

Request:

```json
{
  "requestId": "client-generated-uuid",
  "question": "Compare ADC accuracy",
  "sourceRefs": [
    {"sourceId": "src_1", "parseRevisionId": "pr_4"}
  ],
  "model": "deepseek-v4-flash",
  "language": "zh"
}
```

### Report stream

```http
POST /api/pin2pin/v2/workspaces/{workspaceId}/reports/stream
```

The request uses the same explicit `sourceRefs` contract and requires at least two ready or degraded Sources.

### Idempotency

`requestId` is unique within a Workspace. Repeating a completed or in-progress request must not create a duplicate charge, message, or Report Artifact.

## Streaming event contract

Both question and report streams use typed events:

| Event | Purpose |
| --- | --- |
| `request.accepted` | Confirms request ID, billing decision, and locked source revisions |
| `tool.started` | Adds or updates a Pi trace step |
| `tool.completed` | Completes a trace step with a safe summary |
| `message.delta` | Appends ordinary assistant text |
| `message.completed` | Supplies canonical final Markdown and message ID |
| `artifact.started` | Creates a generating Report Artifact |
| `artifact.section` | Replaces one validated report section |
| `artifact.completed` | Supplies the validated final Artifact |
| `quota.updated` | Updates quota and balance state |
| `request.failed` | Supplies a stable error code, retryability, and safe message |

The adapter owns compatibility with legacy event names during migration. Components consume only the typed internal event model.

## Markdown and Report Artifact contract

### Ordinary answers

- Render standard GFM through Pi Web UI's Markdown component.
- Do not rewrite valid Markdown with broad regular expressions.
- Sanitize generated HTML before insertion.
- If the renderer or sanitizer is unavailable, render escaped plain text.
- During streaming, update stable blocks; run the final full render on `message.completed`.
- Render formulas only after a complete delimiter pair is available.

### Structured reports

Core comparison information is not encoded only as a Markdown table.

A Report Artifact contains:

```ts
interface ReportArtifact {
  id: string;
  workspaceId: string;
  status: "generating" | "completed" | "failed";
  sourceRefs: SourceRevisionRef[];
  title: string;
  summary: NarrativeBlock[];
  comparisonSections: ComparisonSection[];
  conclusions: Conclusion[];
  risks: RiskItem[];
  citations: Citation[];
  exportMarkdown: string;
}
```

Each `ComparisonSection` contains typed headers and rows. Cells render as text or a documented rich-cell type, never arbitrary model HTML.

`artifact.completed` is accepted only after schema validation. An invalid final event leaves the Artifact incomplete and exposes a retryable error without overwriting the last valid section state.

## Error handling

### Source errors

- One failed Source does not block other Sources.
- A degraded Source displays engine, quality level, OCR capability, and warnings.
- Retry starts a new Parse Revision and does not mutate evidence already referenced by a completed Report Artifact.
- Unsupported, encrypted, damaged, scanned, oversized, and timed-out PDFs have distinct error codes.

### Stream errors

- Preserve already received text and Artifact sections.
- Display errors in a separate status block.
- Do not replace valid content with an error string.
- Offer retry only for retryable codes.
- Reuse the request ID when resuming the same logical operation.

### Citation errors

- A citation is verified only against the locked Parse Revision.
- Missing or mismatched evidence is labeled `unverified`.
- The UI never displays an unverified citation with verified styling.

### Security errors

- All Workspace, Source, message, report, and download access is server-authorized.
- Browser state, IndexedDB, DOM selection, source IDs, and filenames are not authorization evidence.
- Tool trace text and model-generated content are untrusted.
- PDF preview URLs are user-scoped and time-bounded or session-authorized.

## Persistence

The server persists Workspace membership, Source references, canonical messages, trace summaries, and Report Artifacts.

Browser storage may cache non-authoritative presentation state:

- active panel;
- drawer state;
- last selected Artifact tab;
- optimistic upload progress.

Reloading always reconciles with the Workspace snapshot. Browser storage never grants access or decides which Parse Revision is current.

## Compatibility and rollout

1. Add the v2 facade and contract fixtures.
2. Build the new workbench at `/chip/compare-v2`.
3. Keep `/chip/compare` and the old APIs operational.
4. Enable the new route for internal users through a server-controlled flag.
5. Compare error rates, successful source parsing, completed questions, completed reports, and fallback use.
6. Increase traffic gradually.
7. Make v2 the default only after the acceptance suite and production gates pass.

Rollback changes routing only. It does not delete or rewrite Source, Parse Revision, Workspace, or Report Artifact data.

## Testing

### Unit tests

- Source state transitions;
- Workspace reconciliation;
- legacy SSE to internal-event conversion;
- request idempotency handling;
- Markdown safe fallback;
- Report Artifact schema validation;
- citation revision matching.

### Contract tests

Frontend adapters and Spring controllers consume the same versioned JSON fixtures for:

- Workspace snapshots;
- every Source state;
- question stream events;
- report stream events;
- retryable and terminal errors.

### Component tests

- choose, drag, upload, remove, link, and retry Sources;
- open PDF and parsed evidence;
- switch Report/PDF/Evidence/Citation tabs;
- stream and finalize answers;
- stream and validate Report Artifacts;
- mobile Source and Artifact drawers.

### End-to-end tests

The primary scenario is:

1. open a Workspace;
2. upload two PDFs;
3. wait for usable Parse Revisions;
4. select both Sources;
5. ask a grounded question;
6. generate a comparison;
7. open a citation at the matching PDF page;
8. reload;
9. verify Sources, messages, trace, Artifact, and revision references are restored.

Regression fixtures include scanned PDFs, multicolumn datasheets, complex tables, formulas, long filenames, malformed Markdown, malicious HTML, and interrupted streams.

### Visual regression

Capture:

- desktop workbench;
- Source state variants;
- long report tables;
- PDF and citation views;
- mobile Source drawer;
- mobile Artifact drawer;
- empty, loading, degraded, failed, and restored states.

## Acceptance criteria

The first phase is complete only when:

1. Source selection in the UI exactly matches source references received by question and report endpoints.
2. Preview evidence, questions, comparisons, and citations use the same locked Parse Revision.
3. Every Source visibly reaches `ready`, `degraded`, or `failed` without false timeout polling.
4. Ordinary Markdown renders headings, lists, tables, code, formulas, Chinese emphasis, and safe links consistently.
5. Report tables and citations survive reload without being reparsed from Markdown.
6. Workspace restore returns Sources, messages, trace summaries, and Report Artifacts.
7. The production bundle has no CDN runtime dependency.
8. Sanitization failure results in escaped text, never unsanitized HTML.
9. The old route remains available as a server-controlled fallback.
10. Desktop completes the full primary scenario and mobile supports its functional equivalent through drawers.

## Deferred work

- publish Report Artifacts as blog articles;
- advanced Studio editing;
- complete Pi remote Agent Runtime migration;
- cross-Workspace Source library UX beyond explicit reuse;
- generalized OCR and visual-diagram understanding;
- retirement of legacy APIs and UI.
