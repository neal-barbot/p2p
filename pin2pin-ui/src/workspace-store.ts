import type { WorkspaceLoadError, WorkspaceSnapshot } from "./contracts";
import {
  HttpSessionAdapter,
  type SessionAdapter,
  WorkspaceLoadException,
} from "./session-adapter";
type StoreListener = () => void;

export class WorkspaceStore {
  status: "idle" | "loading" | "ready" | "error" = "idle";
  snapshot: WorkspaceSnapshot | null = null;
  error: WorkspaceLoadError | null = null;

  private readonly listeners = new Set<StoreListener>();

  constructor(private readonly sessionAdapter: SessionAdapter = new HttpSessionAdapter()) {}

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
      this.snapshot = await this.sessionAdapter.load(workspaceId);
      this.status = "ready";
    } catch (error) {
      this.error =
        error instanceof WorkspaceLoadException
          ? error.detail
          : {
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
