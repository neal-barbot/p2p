# Pin2Pin Release Candidate Integration Design

Date: 2026-07-28

Status: Approved for implementation planning

## Summary

Integrate the existing `codex/issue-2-pi-workspace-shell` delivery branch into
`main` through one Release Candidate pull request.

The branch is already an integrated customer-delivery candidate. It contains
the Pi workbench, stable Source and Parse Revision contracts, grounded
questions, comparison routing, PyMuPDF4LLM parsing, deployment support, and
main-site handoff authentication. The integration must preserve that history,
verify the branch as one release unit, and avoid adding Craft Headless Source
Gateway implementation to the pull request.

## Current repository state

- Local `main` is clean and contains two commits not yet present on
  `origin/main`.
- `codex/issue-2-pi-workspace-shell` contains the local `main` history plus 23
  delivery commits and is already pushed to its remote branch.
- The delivery branch is not merged and does not have an open pull request.
- The delivery worktree contains one untracked, completed handoff SSO
  implementation plan.
- The delivery branch replaces Docling with PyMuPDF4LLM.
- Craft Headless Source Gateway is a later, independently deployed service and
  is not part of this integration.

## Decisions

### One Release Candidate pull request

Use one pull request from `codex/issue-2-pi-workspace-shell` into `main`.

- Do not fast-forward `main` directly.
- Do not split the branch into stacked pull requests.
- Do not squash, rebase, or force-push the existing delivery history.
- Use a normal merge commit after all release gates pass.
- Restrict pre-merge changes to release blockers and accurate release
  documentation.

This preserves the existing integrated history while providing one review,
continuous-integration, rollback, and release-evidence boundary.

### PyMuPDF4LLM parser baseline

Keep the delivery branch's current PyMuPDF4LLM implementation as the single
primary structured PDF parser.

- Do not restore Docling as the primary parser.
- Do not require a Docling versus PyMuPDF4LLM comparison before this release.
- Parse Revisions identify the PyMuPDF4LLM engine and version.
- A PDF without a usable text layer or failing quality validation becomes
  explicitly `degraded` or `failed`.
- PDFBox output remains an explicitly degraded evidence path and cannot be
  represented as a complete structured Parse Revision.
- Historical Docling or engine-less cache entries cannot masquerade as current
  PyMuPDF4LLM revisions. They are treated as missing and regenerated.

### Independent Gateway boundary

The Release Candidate does not implement or embed Craft Headless Source
Gateway.

After this release is integrated:

1. Craft Headless Source Gateway is created in an independent repository.
2. It is independently built, deployed, scaled, and upgraded.
3. Its multi-tenant network contract stabilizes before P2P integration begins.
4. P2P later adds only a thin Gateway client and Craft-style Source selector.

## Integration flow

```text
local main baseline
        |
        | push the two reviewed baseline commits
        v
origin/main
        |
        | compare against the existing delivery branch
        v
codex/issue-2-pi-workspace-shell
        |
        | resolve the untracked plan and run release verification
        v
single Release Candidate pull request
        |
        | GitHub CI and human review
        v
merge commit on main
        |
        | verify and tag
        v
pin2pin-v0.1.0-rc.1
```

The untracked SSO implementation plan is committed only if it accurately
matches the delivered implementation. If it is stale or contradictory, it is
removed from the worktree and excluded from the pull request.

## Release gates

### Repository integrity

- The delivery worktree is clean before the pull request is opened.
- `git diff --check` passes.
- No conflict markers or unresolved merge state remain.
- No real password, API key, OAuth credential, token, or RSA private key is
  committed.
- PyMuPDF4LLM package version, script path, application configuration, and Parse
  Revision engine marker agree.
- The pull request contains no Craft Headless Source Gateway implementation.

### Automated verification

Run the complete local verification set from the delivery worktree:

```bash
./mvnw test
python3 -m unittest discover -s scripts/tests -v

cd pin2pin-ui
npm ci
npm run check
npm test
npm run build
npm run test:browser
```

Validate the production Compose expansion with non-production placeholder
secrets. This check must not start, restart, or mutate a production deployment.

GitHub CI must independently pass:

- Pin2Pin UI type checking, unit tests, and build;
- Spring tests;
- parser unit tests;
- production Compose validation.

### Product behavior

The Release Candidate must demonstrate:

- ordinary Agent questions with zero selected Sources;
- PDF upload followed by a server-owned PyMuPDF4LLM Parse Revision;
- honest `ready`, `degraded`, and `failed` Source states;
- server rejection of tampered `sourceId` or `parseRevisionId` values;
- grounded questions using the selected Parse Revisions;
- two-Source Pin2Pin comparison;
- readable streamed Markdown, comparison tables, and tool trace;
- idempotent `requestId` handling without duplicate messages, reports, or
  charges;
- legacy `/chip/compare` fallback when the V2 interface is disabled.

### Authentication and separate deployment

Verify two independently running application instances:

- the issuer requires an existing authenticated main-site user;
- the consumer establishes its own HTTP session;
- the handoff code expires after 90 seconds and can be consumed only once;
- expired, repeated, malformed, or tampered codes are rejected;
- issuer and consumer do not depend on a shared browser cookie;
- the configured RSA public and private keys form a persistent matching pair;
- disabling handoff preserves normal Java login;
- `scripts/pin2pin-deploy-check.sh` passes as a read-only endpoint check.

## Failure handling

- A failed gate blocks the pull request from merging.
- Fix only release blockers on the delivery branch.
- After any blocker fix, rerun the complete verification set.
- Do not bypass a failure with force-push, skipped tests, direct `main` changes,
  or a disabled required check.
- Record the failure, fix, and verification evidence in the pull request.

## Data compatibility

- Database migrations remain additive, idempotent, and forward compatible.
- Do not drop legacy cache columns, customer data, or handoff records during
  Release Candidate integration.
- Old application code must be able to ignore new tables and columns.
- Old Docling cache data may remain stored, but it is not accepted as the
  current PyMuPDF4LLM Parse Revision.
- Regeneration must preserve the Source identity while creating a new revision
  identity.

## Rollback

Operational rollback does not require destructive database changes:

- set `CHIP_COMPARE_V2_ENABLED=false` to return users to `/chip/compare`;
- set the handoff role to `disabled` to stop cross-deployment handoff;
- retain normal Java login;
- revert the Release Candidate merge commit for a severe code regression;
- do not reverse an additive migration by dropping tables or customer data.

The legacy route and feature flag are required until a later rollout decision
explicitly removes them.

## Merge and tag

After local gates, GitHub CI, and human review pass:

1. Merge using a normal merge commit.
2. Verify local `main` and `origin/main` resolve to the merge result.
3. Run the post-merge read-only deployment check.
4. Create `pin2pin-v0.1.0-rc.1` at the verified merge commit.
5. Record the tag, verification evidence, known limitations, and rollback
   controls in the pull request.

Do not create the tag before the merge commit is verified.

## Completion criteria

Stage one is complete when:

- the Release Candidate pull request is merged;
- the verified merge commit is tagged `pin2pin-v0.1.0-rc.1`;
- local and remote `main` agree;
- both relevant worktrees are clean;
- release evidence and known limitations are recorded;
- PyMuPDF4LLM is the documented parser baseline;
- Craft Headless Source Gateway work starts only in its independent repository.

## Out of scope

- Implementing Craft Headless Source Gateway;
- adding MCP, REST API, or Local Craft Sources to P2P;
- changing the selected PDF parser again;
- removing the legacy comparison route;
- destructive database cleanup;
- redesigning the already delivered Pi workbench;
- adding features unrelated to Release Candidate blockers.
