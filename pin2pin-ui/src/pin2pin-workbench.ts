import { css, html, LitElement, nothing } from "lit";
import { customElement, property, state } from "lit/decorators.js";
import type { SourceStatus } from "./contracts";
import { P2pAgentAdapter } from "./p2p-agent-adapter";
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

  private readonly store = new WorkspaceStore();
  private readonly agentAdapter = new P2pAgentAdapter();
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
    this.unsubscribeStore = this.store.subscribe(() => this.requestUpdate());
    window.addEventListener("keydown", this.onKeyDown);
  }

  disconnectedCallback(): void {
    this.unsubscribeStore?.();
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
            <h1>${snapshot.workspace.title}</h1>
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
            <div class="region-heading">
              <p class="eyebrow">Grounded research</p>
              <h2>Conversation</h2>
            </div>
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
        <h2>Sources</h2>
      </div>
      <div class="region-body">
        ${
          sources.length === 0
            ? html`<p class="empty-copy">此 Workspace 尚未链接 Source。</p>`
            : sources.map(
                (source) => html`
                  <article class="source-tile">
                    <span class="status-dot status-${source.status}" aria-hidden="true"></span>
                    <div>
                      <strong>${source.fileName}</strong>
                      <p>${source.id}</p>
                    </div>
                    <span class="status-label">${sourceStatusLabel(source.status)}</span>
                  </article>
                `,
              )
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

declare global {
  interface HTMLElementTagNameMap {
    "pin2pin-workbench": Pin2PinWorkbench;
  }
}
