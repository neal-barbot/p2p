import { css, html, LitElement, nothing } from "lit";
import { customElement, property, state } from "lit/decorators.js";
import type { SourceStatus, StreamTraceEvent } from "./contracts";
import { P2pAgentAdapter } from "./p2p-agent-adapter";
import { extractReportMarkdown } from "./report-markdown";
import { WorkspaceStore } from "./workspace-store";

type Drawer = "sources" | "artifacts" | null;

@customElement("pin2pin-workbench")
export class Pin2PinWorkbench extends LitElement {
  static styles = css`
    :host {
      display: block;
      min-height: 100vh;
    }
  `;

  @property({ attribute: "workspace-id" }) workspaceId = "";
  @state() private drawer: Drawer = null;
  @state() private traceEvents: StreamTraceEvent[] = [];
  @state() private activeReport: unknown = null;
  @state() private activeReportMarkdown = "";
  @state() private actionError = "";

  private readonly store = new WorkspaceStore();
  private readonly agentAdapter = new P2pAgentAdapter({
    selectedSources: () => this.store.selectedSourceReferences(),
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
    if (event.key === "Escape" && this.drawer) {
      this.closeDrawer();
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
  }

  disconnectedCallback(): void {
    this.unsubscribeStore?.();
    if (this.parsePollTimer) {
      window.clearTimeout(this.parsePollTimer);
    }
    window.removeEventListener("keydown", this.onKeyDown);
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
    return html`
      <div class="workbench">
        <header class="workbench-header" ?inert=${this.drawer !== null}>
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
            <a class="legacy-link" href="/chip/compare">返回旧版</a>
          </div>
        </header>

        <main class="workspace-grid" ?inert=${this.drawer !== null}>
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
              ?disabled=${this.store.uploadingSource}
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
            ? html`<p class="empty-copy">上传两份芯片 PDF，即可做 Pin2Pin 对比。无资料时仍可直接问 Agent。</p>`
            : sources.map(
                (source) => html`
                  <article class="source-tile">
                    <input
                      class="source-checkbox"
                      type="checkbox"
                      aria-label=${`选择 ${source.fileName}`}
                      .checked=${this.store.selectedSourceIds.has(source.id)}
                      ?disabled=${!source.evidenceUsable}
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
                    ${
                      source.status === "failed" || source.status === "degraded"
                        ? html`
                            <button
                              class="source-retry"
                              type="button"
                              @click=${() => this.store.retrySource(this.workspaceId, source.id)}
                            >
                              重新解析
                            </button>
                          `
                        : nothing
                    }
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
    return html`
      <div class="region-heading">
        <p class="eyebrow">Research output</p>
        <h2>Artifacts</h2>
      </div>
      <div class="region-body artifact-list">
        ${
          this.activeReport
            ? html`
                <section class="active-report" aria-label="最新 Pin2Pin 报告">
                  <strong>最新 Pin2Pin 报告</strong>
                  <markdown-block .content=${this.activeReportMarkdown}></markdown-block>
                </section>
              `
            : nothing
        }
        ${
          artifacts.length === 0
            ? html`<p class="empty-copy">生成的 Report Artifact 将显示在这里。</p>`
            : artifacts.map(
                (artifact) => html`
                  <button class="artifact-item" type="button">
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
    if (
      this.activeReportMarkdown ||
      !snapshot?.workspace.activeReportArtifactId
    ) {
      return;
    }
    const latestAssistantMessage = [...snapshot.messages]
      .reverse()
      .find((message) => message.role === "assistant");
    if (latestAssistantMessage) {
      this.activeReport = { restored: true };
      this.activeReportMarkdown = extractReportMarkdown(
        null,
        latestAssistantMessage.content,
      );
    }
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
  return title.trim().toLowerCase() === "ns800rt replacement study"
    ? "Pin2Pin comparison study"
    : title;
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
