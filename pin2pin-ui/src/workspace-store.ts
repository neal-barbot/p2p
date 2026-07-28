import type { WorkspaceLoadError, WorkspaceSnapshot } from "./contracts";

type RequestFn = (input: RequestInfo | URL, init?: RequestInit) => Promise<Response>;
type StoreListener = () => void;

export class WorkspaceStore {
  status: "idle" | "loading" | "ready" | "error" = "idle";
  snapshot: WorkspaceSnapshot | null = null;
  error: WorkspaceLoadError | null = null;

  private readonly listeners = new Set<StoreListener>();

  constructor(
    private readonly request: RequestFn = (input, init) => window.fetch(input, init),
  ) {}

  subscribe(listener: StoreListener): () => void {
    this.listeners.add(listener);
    return () => this.listeners.delete(listener);
  }

  async load(workspaceId: string): Promise<void> {
    this.status = "loading";
    this.snapshot = null;
    this.error = null;
    this.notify();

    try {
      const response = await this.request(
        `/api/pin2pin/v2/workspaces/${encodeURIComponent(workspaceId)}`,
        { credentials: "same-origin" },
      );
      const body: unknown = await response.json();
      if (!response.ok) {
        this.error = toLoadError(body, response.status);
        this.status = "error";
        return;
      }
      this.snapshot = toWorkspaceSnapshot(body);
      this.status = "ready";
    } catch (error) {
      this.error = {
        code: "workspace_unavailable",
        message: error instanceof Error ? error.message : "Workspace 暂时不可用。",
      };
      this.status = "error";
    } finally {
      this.notify();
    }
  }

  private notify(): void {
    for (const listener of this.listeners) {
      listener();
    }
  }
}

function toWorkspaceSnapshot(value: unknown): WorkspaceSnapshot {
  if (!isObject(value) || value.contractVersion !== "2026-07-27" || !isObject(value.workspace)) {
    throw new Error("Workspace snapshot contract is invalid.");
  }
  if (
    typeof value.workspace.id !== "string" ||
    typeof value.workspace.title !== "string" ||
    !Array.isArray(value.workspace.sourceIds) ||
    !Array.isArray(value.sources) ||
    !Array.isArray(value.messages) ||
    !Array.isArray(value.reportArtifacts)
  ) {
    throw new Error("Workspace snapshot contract is incomplete.");
  }
  return value as unknown as WorkspaceSnapshot;
}

function toLoadError(value: unknown, status: number): WorkspaceLoadError {
  if (isObject(value) && typeof value.code === "string" && typeof value.message === "string") {
    return { code: value.code, message: value.message };
  }
  return {
    code: `workspace_http_${status}`,
    message: "Workspace 暂时不可用。",
  };
}

function isObject(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null;
}
