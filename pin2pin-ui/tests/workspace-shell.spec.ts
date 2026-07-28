import { expect, test, type Page } from "@playwright/test";

const snapshot = {
  contractVersion: "2026-07-28",
  workspace: {
    id: "ws_nssine",
    sessionId: 17,
    title: "NS800RT replacement study",
    sourceIds: ["src_17", "src_18"],
    activeReportArtifactId: "rpt_9",
  },
  sources: [
    {
      id: "src_17",
      fileName: "NS800RT7P65.pdf",
      chipPartNumber: "NS800RT7P65",
      status: "ready",
      parseRevisionId: "docling:abc",
      evidenceUsable: true,
      warningCode: null,
      errorCode: null,
    },
    {
      id: "src_18",
      fileName: "Candidate.pdf",
      chipPartNumber: "Candidate",
      status: "ready",
      parseRevisionId: "docling:def",
      evidenceUsable: true,
      warningCode: null,
      errorCode: null,
    },
  ],
  messages: [
    {
      id: "msg_8",
      role: "assistant",
      content: "#历史 Pin2Pin 报告##1.结论\n历史报告正文。",
    },
  ],
  reportArtifacts: [
    {
      id: "rpt_9",
      title: "Pin compatibility",
      status: "completed",
    },
  ],
};

async function stubWorkspace(page: Page): Promise<void> {
  await page.route("**/api/pin2pin/v2/workspaces/ws_nssine", async (route) => {
    if (route.request().method() === "GET") {
      await route.fulfill({ status: 200, contentType: "application/json", body: JSON.stringify(snapshot) });
    } else {
      await route.fallback();
    }
  });
}

test("desktop exposes the three-region Pi Workspace and legacy fallback", async ({ page }) => {
  const pageErrors: string[] = [];
  page.on("pageerror", (error) => pageErrors.push(error.message));
  await page.setViewportSize({ width: 1440, height: 900 });
  await stubWorkspace(page);

  await page.goto("./?workspaceId=ws_nssine");

  await expect(page.getByRole("heading", { name: "Sources" })).toBeVisible();
  await expect(page.getByRole("heading", { name: "Pin2Pin comparison study" })).toBeVisible();
  await expect(page.getByRole("heading", { name: "Conversation" })).toBeVisible();
  await expect(page.getByRole("heading", { name: "Artifacts" })).toBeVisible();
  await expect(page.locator("agent-interface")).toBeVisible();
  await expect(page.locator(".active-report markdown-block h1")).toHaveText("历史 Pin2Pin 报告");
  await expect(page.locator(".active-report markdown-block h2")).toHaveText("1.结论");
  await expect(page.getByRole("link", { name: "返回旧版" })).toHaveAttribute("href", "/chip/compare");
  expect(pageErrors).toEqual([]);
});

test("two selected sources run the Spring-backed Pin2Pin agent and show its report", async ({ page }) => {
  await page.setViewportSize({ width: 1440, height: 900 });
  await stubWorkspace(page);
  let comparisonBody: unknown;
  const malformedReport = [
    "#芯片 Pin2Pin替代分析技术报告##1.产品定义|参数 | A | B |",
    "|---|---|---|",
    "|产品类型|控制器|隔离放大器|",
    "##2.结论",
    "两款芯片不可直接替代。",
  ].join("\n");
  await page.route("**/api/pin2pin/v2/workspaces/ws_nssine/comparisons/stream", async (route) => {
    comparisonBody = route.request().postDataJSON() as unknown;
    await route.fulfill({
      status: 200,
      contentType: "text/event-stream",
      body: [
        'data: {"type":"tool","content":"{\\"toolName\\":\\"parse_sources\\",\\"summary\\":\\"2 revisions locked\\"}"}',
        "",
        `data: ${JSON.stringify({ type: "text_delta", content: malformedReport })}`,
        "",
        `data: ${JSON.stringify({
          type: "report_model",
          content: JSON.stringify({ version: 1, markdown: malformedReport, blocks: [] }),
        })}`,
        "",
        'data: {"type":"done","finished":true}',
        "",
        "",
      ].join("\n"),
    });
  });

  await page.goto("./?workspaceId=ws_nssine");
  await page.getByRole("checkbox", { name: "选择 NS800RT7P65.pdf" }).check();
  await page.getByRole("checkbox", { name: "选择 Candidate.pdf" }).check();
  await page.getByRole("button", { name: "生成 Pin2Pin 对比" }).click();

  await expect(page.getByText("最新 Pin2Pin 报告")).toBeVisible();
  await expect(page.getByText("parse_sources")).toBeVisible();
  const report = page.locator(".active-report markdown-block");
  await expect(report.locator("h1")).toHaveText("芯片 Pin2Pin替代分析技术报告");
  await expect(report.locator("h2")).toHaveText(["1.产品定义", "2.结论"]);
  await expect(report.locator("table")).toContainText("隔离放大器");
  await expect(report).not.toContainText("\\n");
  expect(comparisonBody).toMatchObject({
    sources: [
      { sourceId: "src_17", parseRevisionId: "docling:abc" },
      { sourceId: "src_18", parseRevisionId: "docling:def" },
    ],
  });
});

test("general Agent question works before any Source is selected", async ({ page }) => {
  await page.setViewportSize({ width: 1440, height: 900 });
  await stubWorkspace(page);
  let questionBody: unknown;
  await page.route("**/api/pin2pin/v2/workspaces/ws_nssine/questions/stream", async (route) => {
    questionBody = route.request().postDataJSON() as unknown;
    await route.fulfill({
      status: 200,
      contentType: "text/event-stream",
      body: 'data: {"type":"text_delta","content":"这是一个通用 Agent 回答。"}\n\ndata: {"type":"done","finished":true}\n\n',
    });
  });

  await page.goto("./?workspaceId=ws_nssine");
  const composer = page.locator("agent-interface textarea").first();
  await composer.fill("什么是 Pin2Pin？");
  await composer.press("Enter");

  await expect(page.getByText("这是一个通用 Agent 回答。")).toBeVisible();
  expect(questionBody).toMatchObject({
    question: "什么是 Pin2Pin？",
    sources: [],
    modelName: "deepseek-v4-flash",
  });
});

test("a typed Pin2Pin report request uses the full comparison pipeline", async ({ page }) => {
  await page.setViewportSize({ width: 1440, height: 900 });
  await stubWorkspace(page);
  let comparisonBody: unknown;
  let questionCalls = 0;
  await page.route("**/api/pin2pin/v2/workspaces/ws_nssine/questions/stream", async (route) => {
    questionCalls += 1;
    await route.fulfill({
      status: 200,
      contentType: "text/event-stream",
      body: 'data: {"type":"error","content":"wrong pipeline"}\n\n',
    });
  });
  await page.route("**/api/pin2pin/v2/workspaces/ws_nssine/comparisons/stream", async (route) => {
    comparisonBody = route.request().postDataJSON() as unknown;
    const report = "# 全文 Pin2Pin 报告\n\n已读取所选 Datasheet 全文。";
    await route.fulfill({
      status: 200,
      contentType: "text/event-stream",
      body: [
        `data: ${JSON.stringify({
          type: "tool",
          content: JSON.stringify({
            phase: "start",
            toolName: "datasheet_prepare",
            toolCallId: "datasheet_prepare-start",
            summary: "准备上下文",
          }),
        })}`,
        "",
        `data: ${JSON.stringify({
          type: "tool",
          content: JSON.stringify({
            phase: "end",
            toolName: "datasheet_prepare",
            toolCallId: "datasheet_prepare-end",
            summary: "全文上下文已注入（2 个 datasheet），直接对比",
          }),
        })}`,
        "",
        `data: ${JSON.stringify({ type: "text_delta", content: report })}`,
        "",
        `data: ${JSON.stringify({
          type: "report_model",
          content: JSON.stringify({ version: 1, markdown: report, blocks: [] }),
        })}`,
        "",
        'data: {"type":"done","finished":true}',
        "",
        "",
      ].join("\n"),
    });
  });

  await page.goto("./?workspaceId=ws_nssine");
  await page.getByRole("checkbox", { name: "选择 NS800RT7P65.pdf" }).check();
  await page.getByRole("checkbox", { name: "选择 Candidate.pdf" }).check();
  const composer = page.locator("agent-interface textarea").first();
  await composer.fill("请生成所选芯片的 Pin2Pin 对比报告。");
  await composer.press("Enter");

  await expect(page.locator(".active-report markdown-block h1")).toHaveText("全文 Pin2Pin 报告");
  await expect(page.locator(".trace-panel p")).toHaveCount(1);
  await expect(page.locator(".trace-panel p")).toContainText("全文上下文已注入");
  expect(questionCalls).toBe(0);
  expect(comparisonBody).toMatchObject({
    prompt: "请生成所选芯片的 Pin2Pin 对比报告。",
    sources: [
      { sourceId: "src_17", parseRevisionId: "docling:abc" },
      { sourceId: "src_18", parseRevisionId: "docling:def" },
    ],
  });
});

test("mobile keeps conversation primary and drawers restore keyboard focus", async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await stubWorkspace(page);

  await page.goto("./?workspaceId=ws_nssine");

  await expect(page.getByRole("heading", { name: "Conversation" })).toBeVisible();
  await expect(page.getByRole("heading", { name: "Sources" })).toBeHidden();
  await expect(page.getByRole("heading", { name: "Artifacts" })).toBeHidden();

  const composer = page.locator("agent-interface textarea").first();
  await composer.fill("draft survives");
  const sourceTrigger = page.getByRole("button", { name: "打开 Sources" });
  const artifactTrigger = page.getByRole("button", { name: "打开 Artifacts" });
  await sourceTrigger.focus();
  await page.keyboard.press("Tab");
  await expect(artifactTrigger).toBeFocused();
  await page.keyboard.press("Shift+Tab");
  await expect(sourceTrigger).toBeFocused();
  await sourceTrigger.press("Enter");
  await expect(page.getByRole("dialog", { name: "Sources" })).toBeVisible();
  await expect(page.getByRole("button", { name: "关闭 Sources" })).toBeFocused();
  await expect(page.locator(".workspace-grid")).toHaveAttribute("inert", "");
  await page.keyboard.press("Tab");
  await expect(page.getByRole("button", { name: "关闭 Sources" })).toBeFocused();
  await page.keyboard.press("Escape");
  await expect(sourceTrigger).toBeFocused();
  await expect(composer).toHaveValue("draft survives");

  await artifactTrigger.focus();
  await artifactTrigger.press("Enter");
  await expect(page.getByRole("dialog", { name: "Artifacts" })).toBeVisible();
  await expect(page.getByRole("button", { name: "关闭 Artifacts" })).toBeFocused();
  await page.keyboard.press("Shift+Tab");
  await expect(page.getByRole("button", { name: "Pin compatibility" })).toBeFocused();
});

test("unauthorized Workspace loading exposes a working legacy fallback", async ({ page }) => {
  await page.route("**/api/pin2pin/v2/workspaces/ws_private", async (route) => {
    await route.fulfill({
      status: 403,
      contentType: "application/json",
      body: JSON.stringify({
        code: "workspace_forbidden",
        message: "你没有访问此 Workspace 的权限。",
      }),
    });
  });

  await page.goto("./?workspaceId=ws_private");

  await expect(page.getByRole("heading", { name: "无法打开新版工作台" })).toBeVisible();
  await page.getByRole("link", { name: "返回旧版" }).click();
  await expect(page).toHaveURL(/\/chip\/compare$/);
});
