import { css, html, LitElement, nothing } from "lit";
import { customElement, property, state } from "lit/decorators.js";
import { logoutAndRedirect } from "./auth-redirect";
import type { SourceStatus, StreamTraceEvent } from "./contracts";
import { P2pAgentAdapter } from "./p2p-agent-adapter";
import { extractReportMarkdown } from "./report-markdown";
import { WorkspaceStore } from "./workspace-store";

type Drawer = "sources" | "artifacts" | null;
const HARVEY_SETTINGS_URL = "https://harveycode.com/settings";

@customElement("pin2pin-workbench")
export class Pin2PinWorkbench extends LitElement {
  static styles = css`
    :host {
      display: block;
      min-height: 100vh;
    }
  `;

  @property({ attribute: "workspace-id" }) workspaceId = "";
  @property({ attribute: "username" }) username = "";
  @property({ attribute: "nickname" }) nickname = "";
  @state() private drawer: Drawer = null;
  @state() private traceEvents: StreamTraceEvent[] = [];
  @state() private activeReport: unknown = null;
  @state() private activeReportMarkdown = "";
  @state() private actionError = "";
  @state() private artifactViewerOpen = false;
  @state() private userMenuOpen = false;

  private readonly store = new WorkspaceStore();
  private readonly agentAdapter = new P2pAgentAdapter({
    selectedSources: () => this.store.selectedSourceReferences(),
    allSources: () => this.store.allUsableSourceReferences(),
    onTrace: (event) => {
      const eventKey = traceEventKey(event);
      const existingIndex = eventKey
        ? this.traceEvents.findIndex(
            (existing) => traceEventKey(existing) === eventKey,
          )
        : -1;
      if (existingIndex >= 0) {
        this.traceEvents = this.traceEvents.map((existing, index) =>
          index === existingIndex ? event : existing,
        );
      } else {
        this.traceEvents = [...this.traceEvents.slice(-7), event];
      }
    },
    onReport: (report, streamedMarkdown) => {
      this.activeReport = report;
      this.activeReportMarkdown = extractReportMarkdown(report, streamedMarkdown);
      this.requestUpdate();
    },
  });
  private parsePollTimer?: number;
  private drawerReturnFocus?: HTMLButtonElement;
  private readonly onKeyDown = (event: KeyboardEvent) => {
    if (event.key !== "Escape") {
      return;
    }
    if (this.artifactViewerOpen) {
      this.closeArtifactViewer();
      return;
    }
    if (this.userMenuOpen) {
      this.userMenuOpen = false;
      return;
    }
    if (this.drawer) {
      this.closeDrawer();
    }
  };
  private readonly onDocumentClick = (event: MouseEvent) => {
    if (!this.userMenuOpen) {
      return;
    }
    const target = event.target as Node | null;
    if (target && !this.querySelector(".user-menu")?.contains(target)) {
      this.userMenuOpen = false;
    }
  };
  private readonly onDrawerKeyDown = (event: KeyboardEvent) => {
    if (event.key === "Tab") {
      this.trapDrawerFocus(event);
    }
  };
  private unsubscribeStore?: () => void;

  protected createRenderRoot(): HTMLElement {
    return this;
  }

  connectedCallback(): void {
    super.connectedCallback();
    this.unsubscribeStore = this.store.subscribe(() => {
      if (this.store.snapshot && this.workspaceId) {
        this.agentAdapter.setWorkspace(this.workspaceId, this.store.snapshot);
        this.restoreActiveReport();
        this.scheduleParseRefresh();
      }
      this.requestUpdate();
    });
    window.addEventListener("keydown", this.onKeyDown);
    document.addEventListener("click", this.onDocumentClick);
  }

  disconnectedCallback(): void {
    this.unsubscribeStore?.();
    if (this.parsePollTimer) {
      window.clearTimeout(this.parsePollTimer);
    }
    window.removeEventListener("keydown", this.onKeyDown);
    document.removeEventListener("click", this.onDocumentClick);
    super.disconnectedCallback();
  }

  protected updated(changed: Map<string, unknown>): void {
    if (changed.has("workspaceId") && this.workspaceId) {
      void this.store.load(this.workspaceId);
    }
    if (changed.has("drawer")) {
      if (this.drawer) {
        this.querySelector<HTMLButtonElement>("[data-drawer-close]")?.focus();
      }
    }
    if (changed.has("artifactViewerOpen") && this.artifactViewerOpen) {
      this.querySelector<HTMLButtonElement>("[data-artifact-viewer-close]")?.focus();
    }
  }

  render() {
    if (!this.workspaceId) {
      return this.renderError("workspace_id_required", "缺少 Workspace 标识。");
    }
    if (this.store.status === "idle" || this.store.status === "loading") {
      return html`
        <main class="workspace-state" aria-live="polite">
          <p class="eyebrow">Pin2Pin Research Workspace</p>
          <h1>正在载入 Workspace</h1>
          <p>正在向服务器确认访问权限并恢复研究上下文。</p>
        </main>
      `;
    }
    if (this.store.status === "error" || !this.store.snapshot) {
      return this.renderError(
        this.store.error?.code ?? "workspace_unavailable",
        this.store.error?.message ?? "Workspace 暂时不可用。",
      );
    }

    const snapshot = this.store.snapshot;
    const overlayOpen = this.drawer !== null || this.artifactViewerOpen;
    return html`
      <div class="workbench">
        <header class="workbench-header" ?inert=${overlayOpen}>
          <div>
            <p class="eyebrow">Pin2Pin Research Workspace</p>
            <h1>${displayWorkspaceTitle(snapshot.workspace.title)}</h1>
          </div>
          <div class="header-actions">
            <button
              class="mobile-panel-button"
              data-drawer-trigger="sources"
              aria-haspopup="dialog"
              aria-expanded=${this.drawer === "sources"}
              @click=${(event: MouseEvent) =>
                this.openDrawer("sources", event.currentTarget as HTMLButtonElement)}
            >
              打开 Sources
            </button>
            <button
              class="mobile-panel-button"
              data-drawer-trigger="artifacts"
              aria-haspopup="dialog"
              aria-expanded=${this.drawer === "artifacts"}
              @click=${(event: MouseEvent) =>
                this.openDrawer("artifacts", event.currentTarget as HTMLButtonElement)}
            >
              打开 Artifacts
            </button>
            ${this.renderUserMenu()}
          </div>
        </header>

        <main class="workspace-grid" ?inert=${overlayOpen}>
          <aside class="region source-region" data-region="source">
            ${this.renderSources()}
          </aside>
          <section class="region conversation-region" data-region="conversation">
            <div class="region-heading conversation-heading">
              <div>
                <p class="eyebrow">Grounded research</p>
                <h2>Conversation</h2>
              </div>
              <button
                class="compare-button"
                type="button"
                ?disabled=${this.store.selectedSourceIds.size < 2 || this.agentAdapter.isStreaming}
                @click=${this.startComparison}
              >
                生成 Pin2Pin 对比
              </button>
            </div>
            ${this.actionError ? html`<p class="action-error" role="alert">${this.actionError}</p>` : nothing}
            ${this.renderConversation()}
          </section>
          <aside class="region artifact-region" data-region="artifact">
            ${this.renderArtifacts()}
          </aside>
        </main>

        ${this.drawer ? this.renderDrawer(this.drawer) : nothing}
        ${this.artifactViewerOpen ? this.renderArtifactViewer() : nothing}
      </div>
    `;
  }

  private renderUserMenu() {
    const label = this.nickname.trim() || this.username.trim() || "账户";
    return html`
      <div class="user-menu">
        <button
          class="user-menu-trigger"
          type="button"
          aria-haspopup="menu"
          aria-expanded=${this.userMenuOpen}
          @click=${(event: MouseEvent) => {
            event.stopPropagation();
            this.userMenuOpen = !this.userMenuOpen;
          }}
        >
          ${label}
        </button>
        ${
          this.userMenuOpen
            ? html`
                <div class="user-menu-panel" role="menu">
                  <button
                    role="menuitem"
                    type="button"
                    @click=${() => {
                      this.userMenuOpen = false;
                      void logoutAndRedirect();
                    }}
                  >
                    退出
                  </button>
                </div>
              `
            : nothing
        }
      </div>
    `;
  }

  private renderSources() {
    const sources = this.store.snapshot?.sources ?? [];
    return html`
      <div class="region-heading">
        <p class="eyebrow">Evidence set</p>
        <div class="source-heading-row">
          <h2>Sources</h2>
          <label class="upload-button">
            ${this.store.uploadingSource ? "上传中…" : "上传 PDF"}
            <input
              type="file"
              accept="application/pdf,.pdf"
              ?disabled=${this.store.uploadingSource || Boolean(this.store.deletingSourceId)}
              @change=${this.onSourceFile}
            />
          </label>
        </div>
      </div>
      <div class="region-body">
        ${
          this.store.sourceError
            ? html`<p class="source-error" role="alert">${this.store.sourceError}</p>`
            : nothing
        }
        ${
          sources.length === 0
            ? html`<p class="empty-copy">上传芯片 PDF 即可问答；选择两份后还可生成 Pin2Pin 对比报告。</p>`
            : sources.map(
                (source) => html`
                  <article class="source-tile">
                    <input
                      class="source-checkbox"
                      type="checkbox"
                      aria-label=${`选择 ${source.fileName}`}
                      .checked=${this.store.selectedSourceIds.has(source.id)}
                      ?disabled=${!source.evidenceUsable || Boolean(this.store.deletingSourceId)}
                      @change=${() => this.store.toggleSource(source.id)}
                    />
                    <div>
                      <strong>${source.fileName}</strong>
                      <p>${source.chipPartNumber || source.id}</p>
                      ${
                        source.warningCode
                          ? html`<p class="source-warning">${sourceIssueLabel(source.warningCode)}</p>`
                          : nothing
                      }
                      ${
                        source.errorCode
                          ? html`<p class="source-error">${sourceIssueLabel(source.errorCode)}</p>`
                          : nothing
                      }
                    </div>
                    <div class="source-state">
                      <span class="status-dot status-${source.status}" aria-hidden="true"></span>
                      <span class="status-label">${sourceStatusLabel(source.status)}</span>
                    </div>
                    <div class="source-actions">
                      ${
                        source.status === "failed" || source.status === "degraded"
                          ? html`
                              <button
                                class="source-retry"
                                type="button"
                                ?disabled=${Boolean(this.store.deletingSourceId)}
                                @click=${() => this.store.retrySource(this.workspaceId, source.id)}
                              >
                                重新解析
                              </button>
                            `
                          : nothing
                      }
                      <button
                        class="source-delete"
                        type="button"
                        ?disabled=${this.store.deletingSourceId === source.id}
                        @click=${() => this.onDeleteSource(source.id, source.fileName)}
                      >
                        ${this.store.deletingSourceId === source.id ? "删除中…" : "删除"}
                      </button>
                    </div>
                  </article>
                `,
              )
        }
        ${
          this.store.selectedSourceIds.size > 0
            ? html`<p class="selection-summary">已选择 ${this.store.selectedSourceIds.size} 份证据</p>`
            : nothing
        }
      </div>
    `;
  }

  private renderConversation() {
    return this.agentAdapter.createConversation();
  }

  private renderArtifacts() {
    const artifacts = this.store.snapshot?.reportArtifacts ?? [];
    const panel = this.agentAdapter.createArtifactsPanel();
    const hasReport = Boolean(this.activeReportMarkdown);
    return html`
      <div class="region-heading">
        <p class="eyebrow">Research output</p>
        <div class="source-heading-row">
          <h2>Artifacts</h2>
          <div class="artifact-heading-actions">
            <button
              class="ghost-button"
              type="button"
              ?disabled=${!hasReport}
              @click=${this.openArtifactViewer}
            >
              放大
            </button>
            <button
              class="ghost-button"
              type="button"
              ?disabled=${!hasReport}
              @click=${this.downloadActiveReport}
            >
              下载
            </button>
          </div>
        </div>
      </div>
      <div class="region-body artifact-list">
        ${
          this.activeReport
            ? html`
                <section class="active-report" aria-label="最新 Pin2Pin 报告">
                  <div class="active-report-header">
                    <strong>最新 Pin2Pin 报告</strong>
                    <div class="artifact-heading-actions">
                      <button
                        class="ghost-button"
                        type="button"
                        ?disabled=${!hasReport}
                        @click=${this.openArtifactViewer}
                      >
                        放大
                      </button>
                      <button
                        class="ghost-button"
                        type="button"
                        ?disabled=${!hasReport}
                        @click=${this.downloadActiveReport}
                      >
                        下载
                      </button>
                    </div>
                  </div>
                  <markdown-block .content=${this.activeReportMarkdown}></markdown-block>
                </section>
              `
            : nothing
        }
        ${
          artifacts.length === 0 && !this.activeReport
            ? html`<p class="empty-copy">生成的 Report Artifact 将显示在这里。</p>`
            : artifacts.map(
                (artifact) => html`
                  <button
                    class="artifact-item"
                    type="button"
                    @click=${() => this.onArtifactSelect(artifact.id, artifact.title)}
                  >
                    <span>${artifact.title}</span>
                    <small>${artifact.status}</small>
                  </button>
                `,
              )
        }
      </div>
      ${
        this.traceEvents.length
          ? html`
              <section class="trace-panel" aria-label="Agent 执行轨迹">
                <strong>Agent 执行轨迹</strong>
                ${this.traceEvents.map(
                  (event) => html`
                    <p>
                      <span>${event.toolName ?? event.phase ?? "Agent"}</span>
                      ${event.summary ?? "执行完成"}
                    </p>
                  `,
                )}
              </section>
            `
          : nothing
      }
      <div class="pi-artifact-mount">${panel}</div>
    `;
  }

  private renderArtifactViewer() {
    return html`
      <div
        class="artifact-viewer-backdrop"
        @click=${(event: MouseEvent) => {
          if (event.target === event.currentTarget) {
            this.closeArtifactViewer();
          }
        }}
      >
        <section
          class="artifact-viewer"
          role="dialog"
          aria-modal="true"
          aria-label="Pin2Pin 报告预览"
        >
          <div class="artifact-viewer-header">
            <strong>Pin2Pin 报告</strong>
            <div class="artifact-heading-actions">
              <button
                class="ghost-button"
                type="button"
                ?disabled=${!this.activeReportMarkdown}
                @click=${this.downloadActiveReport}
              >
                下载 Markdown
              </button>
              <button
                type="button"
                class="ghost-button"
                data-artifact-viewer-close
                aria-label="关闭报告预览"
                @click=${this.closeArtifactViewer}
              >
                关闭
              </button>
            </div>
          </div>
          <div class="artifact-viewer-body">
            ${
              this.activeReportMarkdown
                ? html`<markdown-block .content=${this.activeReportMarkdown}></markdown-block>`
                : html`<p class="empty-copy">暂无可预览的报告内容。</p>`
            }
          </div>
        </section>
      </div>
    `;
  }

  private renderDrawer(drawer: Exclude<Drawer, null>) {
    const title = drawer === "sources" ? "Sources" : "Artifacts";
    return html`
      <div class="drawer-backdrop" @click=${(event: MouseEvent) => this.onBackdropClick(event)}>
        <section
          class="mobile-drawer"
          role="dialog"
          aria-modal="true"
          aria-label=${title}
          @keydown=${this.onDrawerKeyDown}
        >
          <div class="drawer-header">
            <span>${title}</span>
            <button
              type="button"
              data-drawer-close
              autofocus
              aria-label=${`关闭 ${title}`}
              @click=${this.closeDrawer}
            >
              关闭
            </button>
          </div>
          <div class="drawer-content">
            ${drawer === "sources" ? this.renderSources() : this.renderArtifacts()}
          </div>
        </section>
      </div>
    `;
  }

  private renderError(code: string, message: string) {
    return html`
      <main class="workspace-state error-state" data-error-code=${code}>
        <p class="eyebrow">Workspace unavailable</p>
        <h1>无法打开新版工作台</h1>
        <p>${message}</p>
        <a class="legacy-link" href="/chip/compare">返回旧版</a>
      </main>
    `;
  }

  private openDrawer(
    drawer: Exclude<Drawer, null>,
    trigger: HTMLButtonElement,
  ): void {
    this.drawerReturnFocus = trigger;
    this.drawer = drawer;
  }

  private closeDrawer = (): void => {
    const returnFocus = this.drawerReturnFocus;
    this.drawer = null;
    void this.updateComplete.then(() => {
      requestAnimationFrame(() => returnFocus?.focus());
    });
  };

  private openArtifactViewer = (): void => {
    if (!this.activeReportMarkdown) {
      return;
    }
    this.artifactViewerOpen = true;
  };

  private closeArtifactViewer = (): void => {
    this.artifactViewerOpen = false;
  };

  private onBackdropClick(event: MouseEvent): void {
    if (event.target === event.currentTarget) {
      this.closeDrawer();
    }
  }

  private readonly onSourceFile = (event: Event): void => {
    const input = event.currentTarget as HTMLInputElement;
    const file = input.files?.[0];
    input.value = "";
    if (file) {
      void this.store.uploadSource(this.workspaceId, file);
    }
  };

  private onDeleteSource(sourceId: string, fileName: string): void {
    if (!window.confirm(`确定删除「${fileName}」吗？此操作不可撤销。`)) {
      return;
    }
    void this.store.deleteSource(this.workspaceId, sourceId);
  }

  private onArtifactSelect(artifactId: string, title: string): void {
    const snapshot = this.store.snapshot;
    if (!snapshot) {
      return;
    }
    // Snapshot artifacts currently carry title/status only; open the latest
    // restored/streamed report body when available.
    if (this.activeReportMarkdown) {
      this.openArtifactViewer();
      return;
    }
    const relatedMessage = [...snapshot.messages]
      .reverse()
      .find((message) => message.role === "assistant" && message.content.includes(title));
    const fallback = [...snapshot.messages]
      .reverse()
      .find((message) => message.role === "assistant");
    const content = relatedMessage?.content ?? fallback?.content;
    if (!content) {
      return;
    }
    this.activeReport = { id: artifactId, title };
    this.activeReportMarkdown = extractReportMarkdown(null, content);
    this.openArtifactViewer();
  }

  private downloadActiveReport = (): void => {
    if (!this.activeReportMarkdown.trim()) {
      return;
    }
    const title = displayWorkspaceTitle(this.store.snapshot?.workspace.title ?? "report");
    const stamp = new Date().toISOString().slice(0, 10);
    const safeTitle = title.replace(/[^\w\u4e00-\u9fff-]+/g, "-").replace(/-+/g, "-") || "report";
    const blob = new Blob([this.activeReportMarkdown], {
      type: "text/markdown;charset=utf-8",
    });
    const url = URL.createObjectURL(blob);
    const anchor = document.createElement("a");
    anchor.href = url;
    anchor.download = `pin2pin-report-${safeTitle}-${stamp}.md`;
    anchor.click();
    URL.revokeObjectURL(url);
  };

  private readonly startComparison = async (): Promise<void> => {
    this.actionError = "";
    this.traceEvents = [];
    this.activeReport = null;
    this.activeReportMarkdown = "";
    try {
      await this.agentAdapter.startComparison();
    } catch (error) {
      this.actionError = error instanceof Error ? error.message : "Pin2Pin 对比失败。";
    }
  };

  private scheduleParseRefresh(): void {
    if (this.parsePollTimer) {
      window.clearTimeout(this.parsePollTimer);
      this.parsePollTimer = undefined;
    }
    const parsing = this.store.snapshot?.sources.some(
      (source) => source.status === "uploading" || source.status === "parsing",
    );
    if (parsing && this.workspaceId) {
      this.parsePollTimer = window.setTimeout(() => {
        this.parsePollTimer = undefined;
        void this.store.refresh(this.workspaceId);
      }, 2000);
    }
  }

  private restoreActiveReport(): void {
    const snapshot = this.store.snapshot;
    if (this.activeReportMarkdown || !snapshot) {
      return;
    }
    const latestAssistantMessage = [...snapshot.messages]
      .reverse()
      .find((message) => message.role === "assistant");
    if (!latestAssistantMessage) {
      return;
    }
    const markdown = extractReportMarkdown(null, latestAssistantMessage.content);
    if (!markdown.trim()) {
      return;
    }
    this.activeReport = {
      id: snapshot.workspace.activeReportArtifactId ?? "restored",
      restored: true,
    };
    this.activeReportMarkdown = markdown;
  }

  private trapDrawerFocus(event: KeyboardEvent): void {
    const drawer = this.querySelector<HTMLElement>(".mobile-drawer");
    if (!drawer) {
      return;
    }
    const focusable = Array.from(
      drawer.querySelectorAll<HTMLElement>(
        'button:not([disabled]), a[href], [tabindex]:not([tabindex="-1"])',
      ),
    ).filter((element) => element.getClientRects().length > 0 && !element.closest("[inert]"));
    if (focusable.length === 0) {
      return;
    }
    const first = focusable[0];
    const last = focusable[focusable.length - 1];
    const active = document.activeElement;
    if (event.shiftKey && active === first) {
      event.preventDefault();
      last.focus();
    } else if (!event.shiftKey && active === last) {
      event.preventDefault();
      first.focus();
    } else if (!drawer.contains(active)) {
      event.preventDefault();
      first.focus();
    }
  }
}

function sourceStatusLabel(status: SourceStatus): string {
  const labels: Record<SourceStatus, string> = {
    uploading: "上传中",
    parsing: "解析中",
    ready: "可用",
    degraded: "降级可用",
    failed: "失败",
  };
  return labels[status];
}

function displayWorkspaceTitle(title: string): string {
  const trimmed = title.trim();
  const lower = trimmed.toLowerCase();
  if (lower === "ns800rt replacement study") {
    return "Pin2Pin comparison study";
  }
  // Legacy pipeline wrote storage keys into session.title — never show those.
  if (lower.startsWith("pin2pin compare analyze:") || /\/src_[a-f0-9]+\.pdf/i.test(trimmed)) {
    return "Pin2Pin comparison study";
  }
  return trimmed || "Pin2Pin comparison study";
}

function sourceIssueLabel(code: string): string {
  const labels: Record<string, string> = {
    docling_failed_pdfbox_fallback: "Docling 解析失败，当前使用纯文本；引用定位可能不完整。",
    pymupdf4llm_failed_pdfbox_fallback:
      "PyMuPDF4LLM 未发现可用文字层，当前使用纯文本；引用定位可能不完整。",
    parse_failed: "PDF 解析失败，请确认文件可读取后重新解析。",
  };
  return labels[code] ?? `Source 处理异常（${code}）`;
}

function traceEventKey(event: StreamTraceEvent): string {
  if (typeof event.toolCallId === "string") {
    return event.toolCallId.replace(/-(?:start|end)$/, "");
  }
  return "";
}

declare global {
  interface HTMLElementTagNameMap {
    "pin2pin-workbench": Pin2PinWorkbench;
  }
}
