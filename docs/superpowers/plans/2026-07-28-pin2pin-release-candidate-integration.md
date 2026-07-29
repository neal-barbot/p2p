# Pin2Pin Release Candidate Integration Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Verify the existing Pin2Pin delivery branch as one release unit, merge it into `main` through a Release Candidate pull request, and tag the verified merge as `pin2pin-v0.1.0-rc.1`.

**Architecture:** Preserve `codex/issue-2-pi-workspace-shell` as the integrated release candidate and keep its existing commit history. Align the remote baseline first, resolve release documentation, run the complete local and GitHub verification gates, merge with a normal merge commit, and retain feature-flag and legacy-route rollback controls.

**Tech Stack:** Git, GitHub CLI, GitHub Actions, Java 17, Spring Boot 3, Maven, Python 3, PyMuPDF4LLM 1.28.0, TypeScript, Lit, Vite, Vitest, Playwright, Docker Compose.

---

## Fixed paths and branches

- Main worktree: `/Users/neal/Downloads/Projects/AI-agent-project/p2p`
- Release Candidate worktree: `/Users/neal/.config/superpowers/worktrees/p2p/codex-issue-2-pi-workspace-shell`
- Base branch: `main`
- Head branch: `codex/issue-2-pi-workspace-shell`
- Design specification: `docs/superpowers/specs/2026-07-28-pin2pin-release-candidate-integration-design.md`
- Existing handoff plan: `docs/superpowers/plans/2026-07-28-pin2pin-main-site-handoff-sso.md`
- This plan: `docs/superpowers/plans/2026-07-28-pin2pin-release-candidate-integration.md`
- Release tag: `pin2pin-v0.1.0-rc.1`

### Task 1: Preserve accurate release documentation

**Files:**
- Modify: `docs/superpowers/plans/2026-07-28-pin2pin-main-site-handoff-sso.md`
- Create: `docs/superpowers/plans/2026-07-28-pin2pin-release-candidate-integration.md`

- [ ] **Step 1: Verify that the handoff plan maps to delivered commits**

Run:

```bash
git log --oneline --reverse 4959842^..3e7305d
```

Expected: the history includes the handoff design, persistence, lifecycle,
controller, tests, validation fixes, and final main-site handoff commit.

- [ ] **Step 2: Add a completed-implementation note to the handoff plan**

Insert immediately after the Tech Stack paragraph:

```markdown
**Implementation status:** Completed on `codex/issue-2-pi-workspace-shell` by
commits `e7ca06c` through `3e7305d`. The checkboxes below preserve the original
implementation sequence; verification evidence is recorded in the Release
Candidate pull request.
```

Expected: the historical plan no longer appears to describe unstarted work.

- [ ] **Step 3: Check documentation formatting**

Run:

```bash
git diff --check -- \
  docs/superpowers/plans/2026-07-28-pin2pin-main-site-handoff-sso.md \
  docs/superpowers/plans/2026-07-28-pin2pin-release-candidate-integration.md
```

Expected: no output and exit code 0.

- [ ] **Step 4: Commit the release plans**

Run:

```bash
git add \
  docs/superpowers/plans/2026-07-28-pin2pin-main-site-handoff-sso.md \
  docs/superpowers/plans/2026-07-28-pin2pin-release-candidate-integration.md
git commit -m "docs: add Pin2Pin release candidate plan"
```

Expected: one documentation-only commit and a clean Release Candidate worktree.

### Task 2: Align the remote baseline

**Files:**
- No file changes.

- [ ] **Step 1: Verify the base and head relationship**

Run from the main worktree:

```bash
git status --short --branch
git rev-list --left-right --count main...codex/issue-2-pi-workspace-shell
git merge-base --is-ancestor main codex/issue-2-pi-workspace-shell
```

Expected:

- `main` has no local file changes;
- the Release Candidate is ahead of `main`;
- the ancestor check exits with code 0.

- [ ] **Step 2: Verify the target GitHub identity**

Run:

```bash
gh auth status
git remote get-url origin
```

Expected: `neal-barbot/p2p` is the target repository and the `neal-barbot`
credential is available.

- [ ] **Step 3: Push the reviewed local baseline**

Temporarily select the target account and always restore the previously active
account, including when the push fails:

```bash
previous_gh_user="$(gh api user --jq .login)"
restore_gh_user() {
  gh auth switch --user "$previous_gh_user" >/dev/null
}
trap restore_gh_user EXIT
gh auth switch --user neal-barbot >/dev/null
git push origin main
restore_gh_user
trap - EXIT
```

Expected: `origin/main` advances to the local `main` commit without a forced
update.

- [ ] **Step 4: Verify local and remote baseline identity**

Run:

```bash
git fetch origin main
test "$(git rev-parse main)" = "$(git rev-parse origin/main)"
```

Expected: exit code 0.

### Task 3: Audit Release Candidate integrity

**Files:**
- No planned file changes. Any failure blocks later tasks.

- [ ] **Step 1: Verify worktree and diff hygiene**

Run from the Release Candidate worktree:

```bash
git status --short --branch
git diff --check main...HEAD
```

Expected: no untracked or modified files and no diff-check output.

- [ ] **Step 2: Scan tracked content for committed secret material**

Run:

```bash
if git grep -n -E \
  'BEGIN (RSA )?PRIVATE KEY|gho_[A-Za-z0-9]{20,}|sk-[A-Za-z0-9]{20,}' \
  -- . \
  ':!docs/superpowers/plans/2026-07-28-pin2pin-release-candidate-integration.md' \
  ':!src/main/resources/static/js/jsencrypt.min.js'
then
  printf 'Tracked secret-like material found; stop before push.\n' >&2
  exit 1
fi
```

`jsencrypt.min.js` is excluded because that vendored library contains the
literal PEM header as part of its key-export implementation; it does not
contain a committed private key. Expected: no other matches and exit code 0.

- [ ] **Step 3: Verify the PyMuPDF4LLM contract is internally consistent**

Run:

```bash
rg -n \
  'pymupdf4llm==1\.28\.0|CURRENT_ENGINE = "pymupdf4llm"|pymupdf4llm:' \
  scripts/requirements-pymupdf4llm.txt \
  src/main/java \
  src/test/java
rg -n 'docling:' src/main/java src/test/java
```

Expected:

- the package pin, current engine, and revision prefix are present;
- `docling:` appears only in explicit legacy-compatibility assertions, if any.

- [ ] **Step 4: Verify the Gateway scope boundary**

Run:

```bash
git diff --name-only main...HEAD | rg -i \
  'craft-headless-source-gateway|connector-gateway|gateway-client'
```

Expected: no output. This Release Candidate contains no Craft Headless Source
Gateway implementation.

### Task 4: Run the complete local verification set

**Files:**
- Generated build output may be refreshed by existing build scripts and must
  match tracked assets before the branch is pushed.

- [ ] **Step 1: Run Spring tests**

Run:

```bash
./mvnw test
```

Expected: `BUILD SUCCESS` with zero failed tests.

- [ ] **Step 2: Run parser tests**

Run:

```bash
python3 -m unittest discover -s scripts/tests -v
```

Expected: all unit tests pass. The real PyMuPDF4LLM integration test may report
an explicit skip only when the optional local runtime is unavailable.

- [ ] **Step 3: Install exact frontend dependencies**

Run:

```bash
cd pin2pin-ui
npm ci
```

Expected: installation completes from `package-lock.json` without modifying the
lockfile.

- [ ] **Step 4: Run TypeScript and Vitest**

Run:

```bash
npm run check
npm test
```

Expected: TypeScript exits with code 0 and all Vitest tests pass.

- [ ] **Step 5: Build the Spring-hosted frontend assets**

Run:

```bash
npm run build
```

Expected: Vite, KaTeX font copying, and Thymeleaf entry synchronization complete
successfully.

- [ ] **Step 6: Run Playwright browser acceptance**

Run:

```bash
npm run test:browser
```

Expected: all workspace-shell browser tests pass.

- [ ] **Step 7: Validate production Compose without starting services**

Run from the Release Candidate root:

```bash
MYSQL_ROOT_PASSWORD=ci-not-a-production-secret \
DEEPSEEK_API_KEY=ci-not-a-production-key \
AGENT_JWT_SECRET=ci-not-a-production-jwt-secret \
docker compose -f docker-compose.yml -f docker-compose.production.yml \
  config >/dev/null
```

Expected: exit code 0 and no services are started or changed.

- [ ] **Step 8: Confirm verification did not create an uncommitted build drift**

Run:

```bash
git status --short
git diff --check
```

Expected: no output. If tracked generated assets changed, inspect and commit only
when they are the deterministic output of the approved source.

### Task 5: Push and open the Release Candidate pull request

**Files:**
- No local file changes.

- [ ] **Step 1: Push the Release Candidate branch**

Run:

```bash
previous_gh_user="$(gh api user --jq .login)"
restore_gh_user() {
  gh auth switch --user "$previous_gh_user" >/dev/null
}
trap restore_gh_user EXIT
gh auth switch --user neal-barbot >/dev/null
git push origin codex/issue-2-pi-workspace-shell
restore_gh_user
trap - EXIT
```

Expected: the remote head advances without a forced update.

- [ ] **Step 2: Verify the remote head**

Run:

```bash
git fetch origin codex/issue-2-pi-workspace-shell
test "$(git rev-parse HEAD)" = \
  "$(git rev-parse origin/codex/issue-2-pi-workspace-shell)"
```

Expected: exit code 0.

- [ ] **Step 3: Create the pull request**

Run:

```bash
TARGET_GH_TOKEN="$(gh auth token --user neal-barbot)"
GH_TOKEN="$TARGET_GH_TOKEN" gh pr create \
  --base main \
  --head codex/issue-2-pi-workspace-shell \
  --title "feat: deliver Pin2Pin Pi Workspace release candidate" \
  --body "$(printf '%s\n' \
    '## Summary' \
    '' \
    '- delivers the Pi Workspace shell with legacy fallback' \
    '- adds server-authorized Sources and Parse Revisions' \
    '- keeps PyMuPDF4LLM as the structured PDF parser' \
    '- adds grounded QA, comparison routing, deployment checks, and handoff SSO' \
    '' \
    '## Verification' \
    '' \
    '- Maven tests' \
    '- Python parser tests' \
    '- TypeScript check and Vitest' \
    '- Playwright browser acceptance' \
    '- production Compose validation' \
    '' \
    '## Rollback' \
    '' \
    '- set CHIP_COMPARE_V2_ENABLED=false for the legacy UI' \
    '- set the handoff role to disabled for normal Java login' \
    '- revert the merge commit without dropping additive migrations' \
    '' \
    'Closes #2' \
    'Closes #3' \
    'Closes #5')"
```

Expected: GitHub returns one pull request URL.

### Task 6: Pass GitHub gates and merge

**Files:**
- No local file changes.

- [ ] **Step 1: Inspect the pull request metadata and changed-file set**

Run:

```bash
TARGET_GH_TOKEN="$(gh auth token --user neal-barbot)"
GH_TOKEN="$TARGET_GH_TOKEN" gh pr view \
  --json number,title,baseRefName,headRefName,isDraft,mergeable,url
GH_TOKEN="$TARGET_GH_TOKEN" gh pr diff --name-only
```

Expected:

- base is `main`;
- head is `codex/issue-2-pi-workspace-shell`;
- the pull request is not a draft;
- no Craft Headless Source Gateway implementation appears.

- [ ] **Step 2: Wait for required GitHub checks**

Run:

```bash
TARGET_GH_TOKEN="$(gh auth token --user neal-barbot)"
GH_TOKEN="$TARGET_GH_TOKEN" gh pr checks --watch --interval 10
```

Expected: all required checks complete successfully. A failed or cancelled check
blocks merge.

- [ ] **Step 3: Merge with a normal merge commit**

Run:

```bash
TARGET_GH_TOKEN="$(gh auth token --user neal-barbot)"
GH_TOKEN="$TARGET_GH_TOKEN" gh pr merge --merge
```

Expected: GitHub reports the pull request merged. Do not use `--squash`,
`--rebase`, or branch deletion while the head branch is attached to a worktree.

- [ ] **Step 4: Update local main without rewriting history**

Run from the main worktree:

```bash
git pull --ff-only origin main
git status --short --branch
```

Expected: local `main` advances to the remote merge result and remains clean.

### Task 7: Verify and tag the merged release candidate

**Files:**
- No file changes.

- [ ] **Step 1: Verify the merge topology**

Run from the main worktree:

```bash
git fetch origin main
test "$(git rev-parse main)" = "$(git rev-parse origin/main)"
git log -1 --format='%P'
```

Expected: local and remote `main` match, and the latest commit has two parents.

- [ ] **Step 2: Run the read-only deployment check**

Run against the local non-production Agent instance:

```bash
PIN2PIN_BASE_URL=http://127.0.0.1:8082 \
  scripts/pin2pin-deploy-check.sh
```

Expected: `/login`, `/chip/compare-v2`, the static entry, and the frontend asset
all report `PASS`. If the non-production instance is not running, start it with
the documented non-production configuration before retrying; do not point this
check at production.

- [ ] **Step 3: Create the annotated Release Candidate tag**

Run:

```bash
git tag -a pin2pin-v0.1.0-rc.1 \
  -m "Pin2Pin Pi Workspace release candidate 1"
git show --no-patch --decorate pin2pin-v0.1.0-rc.1
```

Expected: the tag points to the verified merge commit.

- [ ] **Step 4: Push and verify the tag**

Run:

```bash
previous_gh_user="$(gh api user --jq .login)"
restore_gh_user() {
  gh auth switch --user "$previous_gh_user" >/dev/null
}
trap restore_gh_user EXIT
gh auth switch --user neal-barbot >/dev/null
git push origin pin2pin-v0.1.0-rc.1
restore_gh_user
trap - EXIT
git ls-remote --tags origin refs/tags/pin2pin-v0.1.0-rc.1
```

Expected: the remote returns the annotated tag reference.

- [ ] **Step 5: Record final repository state**

Run:

```bash
git status --short --branch
git -C /Users/neal/.config/superpowers/worktrees/p2p/codex-issue-2-pi-workspace-shell \
  status --short --branch
```

Expected:

- `main` is clean and agrees with `origin/main`;
- the Release Candidate worktree has no uncommitted files;
- the head branch remains available for audit until the worktree is retired
  separately.

## Self-review

- **Spec coverage:** Tasks 1-3 cover repository integrity, parser consistency,
  documentation, remote alignment, and the independent Gateway boundary. Task 4
  covers all local verification gates. Tasks 5-6 cover the single pull request,
  GitHub checks, and merge method. Task 7 covers post-merge verification,
  rollback-safe deployment checking, and the RC tag.
- **Placeholder scan:** The plan contains no deferred implementation markers.
- **Type and name consistency:** All tasks use
  `codex/issue-2-pi-workspace-shell`, `main`,
  `pin2pin-v0.1.0-rc.1`, PyMuPDF4LLM, and the same fixed worktree paths.
