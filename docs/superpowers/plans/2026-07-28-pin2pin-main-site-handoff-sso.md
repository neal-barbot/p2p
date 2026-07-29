# Pin2Pin Main-Site Handoff SSO Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Let a logged-in main-site user enter a separately deployed Pin2Pin Agent through a 90-second, database-backed, single-use handoff code.

**Architecture:** The issuer deployment stores only a SHA-256 hash of a random code in shared MySQL. The consumer deployment atomically consumes that row, loads the existing `AdminDO`, and writes the same HTTP Session attributes as normal Java login. The two deployments never share browser cookies.

**Tech Stack:** Spring Boot 3, Jakarta Servlet Session, MyBatis annotations, MySQL 8, JUnit 5, MockMvc.

**Implementation status:** Completed on `codex/issue-2-pi-workspace-shell` by
commits `e7ca06c` through `3e7305d`. The checkboxes below preserve the original
implementation sequence; verification evidence is recorded in the Release
Candidate pull request.

---

## File structure

- Create: `src/main/resources/sql/20260728_pin2pin_handoff.sql` — schema for one-time codes.
- Create: `src/main/java/com/babata/chip/config/Pin2PinHandoffProperties.java` — `issuer`, `consumer`, `disabled` configuration.
- Create: `src/main/java/com/babata/chip/repository/entity/Pin2PinHandoffDO.java` — handoff persistence object.
- Create: `src/main/java/com/babata/chip/repository/mapper/Pin2PinHandoffMapper.java` — insert and conditional consume SQL.
- Create: `src/main/java/com/babata/chip/repository/Pin2PinHandoffRepository.java` — persistence boundary.
- Create: `src/main/java/com/babata/chip/service/Pin2PinHandoffService.java` — code lifecycle and URL validation.
- Create: `src/main/java/com/babata/chip/controller/Pin2PinHandoffController.java` — issuer redirect and consumer Session creation.
- Create: `src/test/java/com/babata/chip/service/Pin2PinHandoffServiceTest.java` — code lifecycle tests.
- Create: `src/test/java/com/babata/chip/controller/Pin2PinHandoffControllerTest.java` — endpoint and Session tests.
- Modify: `src/main/resources/application.yml`, `src/main/java/com/babata/chip/config/BlogWebMvcConfigurer.java`, `docs/agents/pin2pin-server-ops.md`.

### Task 1: Persist a one-time handoff record

**Files:**
- Create: `src/main/resources/sql/20260728_pin2pin_handoff.sql`
- Create: `src/main/java/com/babata/chip/repository/entity/Pin2PinHandoffDO.java`
- Create: `src/main/java/com/babata/chip/repository/mapper/Pin2PinHandoffMapper.java`
- Create: `src/main/java/com/babata/chip/repository/Pin2PinHandoffRepository.java`

- [ ] **Step 1: Add the migration**

```sql
CREATE TABLE IF NOT EXISTS pin2pin_handoff (
  id BIGINT NOT NULL AUTO_INCREMENT,
  code_hash CHAR(64) NOT NULL,
  user_id INT NOT NULL,
  workspace_uuid VARCHAR(64) NULL,
  expires_at DATETIME NOT NULL,
  consumed_at DATETIME NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_pin2pin_handoff_code_hash (code_hash),
  KEY idx_pin2pin_handoff_expiry (expires_at)
);
```

- [ ] **Step 2: Add mapper methods including the atomic consume predicate**

```java
@Update("""
  UPDATE pin2pin_handoff SET consumed_at = #{now}
  WHERE code_hash = #{codeHash} AND consumed_at IS NULL AND expires_at > #{now}
  """)
int consume(@Param("codeHash") String codeHash, @Param("now") Date now);

@Select("SELECT id, code_hash, user_id, workspace_uuid, expires_at, consumed_at, created_at "
    + "FROM pin2pin_handoff WHERE code_hash = #{codeHash}")
Pin2PinHandoffDO selectByCodeHash(@Param("codeHash") String codeHash);
```

- [ ] **Step 3: Make repository consumption return a record only when exactly one row changed**

```java
public Pin2PinHandoffDO consume(String codeHash, Date now) {
    return mapper.consume(codeHash, now) == 1 ? mapper.selectByCodeHash(codeHash) : null;
}
```

- [ ] **Step 4: Compile the persistence seam**

Run: `./mvnw -DskipTests compile`

Expected: `BUILD SUCCESS`.

- [ ] **Step 5: Commit**

Run: `git add src/main/resources/sql/20260728_pin2pin_handoff.sql src/main/java/com/babata/chip/repository && git commit -m "feat: persist Pin2Pin handoff codes"`

### Task 2: Build the code lifecycle with tests first

**Files:**
- Create: `src/main/java/com/babata/chip/config/Pin2PinHandoffProperties.java`
- Create: `src/main/java/com/babata/chip/service/Pin2PinHandoffService.java`
- Create: `src/test/java/com/babata/chip/service/Pin2PinHandoffServiceTest.java`
- Modify: `src/main/resources/application.yml`

- [ ] **Step 1: Write failing lifecycle tests**

```java
@Test
void issuedCodeStoresOnlyHashAndCanBeConsumedOnce() {
    String code = service.issue(7, "ws_123");
    assertThat(code).hasSize(64);
    verify(repository).create(argThat(row -> !row.getCodeHash().equals(code)));
    assertThat(service.consume(code)).isPresent();
    assertThat(service.consume(code)).isEmpty();
}

@Test
void disabledRoleRejectsIssueAndConsume() {
    assertThatThrownBy(() -> service.issue(7, null)).isInstanceOf(IllegalStateException.class);
}
```

- [ ] **Step 2: Run the focused test and confirm it fails**

Run: `./mvnw -Dtest=Pin2PinHandoffServiceTest test`

Expected: compilation failure because the service does not exist.

- [ ] **Step 3: Add role configuration and minimal service**

```java
@ConfigurationProperties(prefix = "pin2pin.handoff")
public class Pin2PinHandoffProperties {
    private Role role = Role.disabled;
    private String agentBaseUrl = "";
    private int ttlSeconds = 90;
    public enum Role { disabled, issuer, consumer }
}
```

```java
public String issue(Integer userId, String workspaceUuid) {
    requireRole(Role.issuer);
    String code = HexFormat.of().formatHex(secureRandom.generateSeed(32));
    repository.create(newRecord(sha256(code), userId, workspaceUuid, expiry()));
    return code;
}

public Optional<Pin2PinHandoffDO> consume(String code) {
    requireRole(Role.consumer);
    return Optional.ofNullable(repository.consume(sha256(requireCode(code)), new Date()));
}
```

Require `agentBaseUrl` to be an HTTPS URI with a host and no path, query or fragment. Add defaults:

```yaml
pin2pin:
  handoff:
    role: ${PIN2PIN_HANDOFF_ROLE:disabled}
    agent-base-url: ${PIN2PIN_AGENT_BASE_URL:}
    ttl-seconds: ${PIN2PIN_HANDOFF_TTL_SECONDS:90}
```

- [ ] **Step 4: Run the focused test and commit**

Run: `./mvnw -Dtest=Pin2PinHandoffServiceTest test`

Expected: all lifecycle tests pass.

Run: `git add src/main/java/com/babata/chip/config src/main/java/com/babata/chip/service/Pin2PinHandoffService.java src/test/java/com/babata/chip/service/Pin2PinHandoffServiceTest.java src/main/resources/application.yml && git commit -m "feat: issue and consume Pin2Pin handoff codes"`

### Task 3: Establish the Agent session through fixed redirects

**Files:**
- Create: `src/main/java/com/babata/chip/controller/Pin2PinHandoffController.java`
- Create: `src/test/java/com/babata/chip/controller/Pin2PinHandoffControllerTest.java`
- Modify: `src/main/java/com/babata/chip/config/BlogWebMvcConfigurer.java`

- [ ] **Step 1: Write failing issuer and consumer tests**

```java
@Test
void issuerRedirectsAUserToConfiguredAgent() throws Exception {
    authenticate(7);
    when(service.issue(7, "ws_123")).thenReturn("a".repeat(64));
    mvc.perform(get("/chip/compare-v2/launch").param("workspaceId", "ws_123"))
        .andExpect(status().isFound())
        .andExpect(redirectedUrl("https://p2p.example.com/auth/pin2pin/handoff?code=" + "a".repeat(64)));
}

@Test
void consumerWritesNormalJavaLoginAttributes() throws Exception {
    when(service.consume("a".repeat(64))).thenReturn(Optional.of(handoff(7, "ws_123")));
    when(adminRepository.getAdminById(7)).thenReturn(admin(7));
    mvc.perform(get("/auth/pin2pin/handoff").param("code", "a".repeat(64)))
        .andExpect(status().isFound())
        .andExpect(request().sessionAttribute("userid", 7))
        .andExpect(redirectedUrl("/chip/compare-v2?workspaceId=ws_123"));
}
```

- [ ] **Step 2: Run controller tests and confirm they fail**

Run: `./mvnw -Dtest=Pin2PinHandoffControllerTest test`

Expected: compilation failure because the controller does not exist.

- [ ] **Step 3: Implement both endpoints**

```java
@GetMapping("/chip/compare-v2/launch")
public void launch(@RequestParam(required = false) String workspaceId, HttpServletResponse response) throws IOException {
    UserContext user = requireLoggedInUser();
    response.sendRedirect(service.agentHandoffUrl(service.issue(user.getUserid(), normalize(workspaceId))));
}

@GetMapping("/auth/pin2pin/handoff")
public void consume(@RequestParam String code, HttpServletRequest request, HttpServletResponse response) throws IOException {
    Pin2PinHandoffDO handoff = service.consume(code).orElseThrow(UnauthorizedException::new);
    AdminDO admin = requireAdmin(handoff.getUserId());
    writeLoginSession(request.getSession(true), admin);
    response.sendRedirect(handoff.getWorkspaceUuid() == null ? "/chip/compare-v2" : "/chip/compare-v2?workspaceId=" + handoff.getWorkspaceUuid());
}
```

`writeLoginSession` writes `userid`, `username`, `nickname`, `sex`, `authority` and 24-hour expiry exactly as `AdminRestController.login`. `normalize` only allows `[A-Za-z0-9_-]{1,64}`. Exclude only `/auth/pin2pin/handoff` from `LoginHandlerInterceptor`; the issuer remains protected by `/chip/**`.

- [ ] **Step 4: Add rejection tests, run, and commit**

Add tests for invalid code, repeated code, invalid workspace ID, disabled role and missing Agent URL. Run: `./mvnw -Dtest=Pin2PinHandoffControllerTest test`

Expected: all tests pass.

Run: `git add src/main/java/com/babata/chip/controller/Pin2PinHandoffController.java src/test/java/com/babata/chip/controller/Pin2PinHandoffControllerTest.java src/main/java/com/babata/chip/config/BlogWebMvcConfigurer.java && git commit -m "feat: hand off main-site sessions to Pin2Pin"`

### Task 4: Complete deployment documentation and full verification

**Files:**
- Modify: `docs/agents/pin2pin-server-ops.md`

- [ ] **Step 1: Document two deployment roles**

Add:

```dotenv
# main-site instance
PIN2PIN_HANDOFF_ROLE=issuer
PIN2PIN_AGENT_BASE_URL=https://p2p.example.com

# Agent instance
PIN2PIN_HANDOFF_ROLE=consumer
```

State that both instances use the same MySQL database and the Agent origin is HTTPS.

- [ ] **Step 2: Run complete verification**

Run:

```bash
./mvnw test
cd pin2pin-ui && npm run check && npm test -- --run
cd .. && python3 -m unittest discover -s scripts/tests -v
MYSQL_ROOT_PASSWORD=ci-not-a-production-secret DEEPSEEK_API_KEY=ci-not-a-production-key AGENT_JWT_SECRET=ci-not-a-production-jwt-secret docker compose -f docker-compose.yml -f docker-compose.production.yml config >/dev/null
```

Expected: Maven, TypeScript, Vitest and Compose pass; optional real PyMuPDF4LLM integration may skip when its runtime is absent.

- [ ] **Step 3: Manually verify two live instances and commit**

Login to issuer, open `/chip/compare-v2/launch?workspaceId=<owned-workspace-uuid>`, and confirm consumer reaches the Workspace without its login form. Reusing the handoff URL must return 401. Set either role to `disabled` and confirm `/login` remains functional.

Run: `git add docs/agents/pin2pin-server-ops.md && git commit -m "docs: add Pin2Pin handoff deployment steps"`

## Self-review

- Spec coverage: Tasks 1–3 cover hash-only storage, 90-second expiry, atomic single use, fixed HTTPS redirect, independent Agent session and Java-login fallback. Task 4 covers two-server configuration, verification and rollback through `disabled`.
- Placeholder scan: no deferred implementation markers remain.
- Type consistency: all tasks use `Pin2PinHandoffDO`, `Pin2PinHandoffRepository`, `Pin2PinHandoffService`, `workspaceUuid`, `issuer`, `consumer`, and `disabled` consistently.
