# Pin2Pin Research Workspace

Pin2Pin Research Workspace helps a user study semiconductor datasheets, ask grounded questions, and produce comparison reports from selected sources.

## Language

**Workspace**:
A user-owned research context containing a conversation, selected sources, and generated report artifacts.
_Avoid_: Chat, notebook, project

**Source**:
A user-owned datasheet that can be explicitly linked to one or more workspaces.
_Avoid_: File, attachment, PDF item

**Parse Revision**:
The canonical machine-readable interpretation of a source used as evidence by questions and comparisons.
_Avoid_: Markdown cache, extracted text

**Report Artifact**:
A structured comparison result generated inside a workspace from specific sources and parse revisions.
_Avoid_: AI answer, Markdown report

## Relationships

- A **Workspace** links zero or more **Sources**
- A **Source** can be linked to one or more **Workspaces**
- A **Source** has one current **Parse Revision**
- A **Report Artifact** belongs to exactly one **Workspace**
- A **Report Artifact** references two or more **Sources** and their **Parse Revisions**

## Example dialogue

> **Dev:** "Should a previously uploaded **Source** automatically appear in a new **Workspace**?"
> **Domain expert:** "No. The user explicitly links it, and every **Report Artifact** records the exact **Parse Revision** used."

## Flagged ambiguities

- "file" previously meant both an uploaded PDF and its extracted text; the canonical terms are **Source** and **Parse Revision**
- "report" previously meant both streamed Markdown and saved comparison data; the saved structured result is a **Report Artifact**
