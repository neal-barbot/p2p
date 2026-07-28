import { expect, test, type Page } from "@playwright/test";

const snapshot = {
  contractVersion: "2026-07-27",
  workspace: {
    id: "ws_nssine",
    title: "NS800RT replacement study",
    sourceIds: ["src_17"],
    activeReportArtifactId: "rpt_9",
  },
  sources: [
    {
      id: "src_17",
      fileName: "NS800RT7P65.pdf",
      status: "ready",
    },
  ],
  messages: [],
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
    await route.fulfill({ status: 200, contentType: "application/json", body: JSON.stringify(snapshot) });
  });
}

test("desktop exposes the three-region Pi Workspace and legacy fallback", async ({ page }) => {
  const pageErrors: string[] = [];
  page.on("pageerror", (error) => pageErrors.push(error.message));
  await page.setViewportSize({ width: 1440, height: 900 });
  await stubWorkspace(page);

  await page.goto("./?workspaceId=ws_nssine");

  await expect(page.getByRole("heading", { name: "Sources" })).toBeVisible();
  await expect(page.getByRole("heading", { name: "Conversation" })).toBeVisible();
  await expect(page.getByRole("heading", { name: "Artifacts" })).toBeVisible();
  await expect(page.locator("agent-interface")).toBeVisible();
  await expect(page.getByRole("link", { name: "返回旧版" })).toHaveAttribute("href", "/chip/compare");
  expect(pageErrors).toEqual([]);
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
