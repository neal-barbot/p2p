import type { WorkspaceLoadError, WorkspaceSnapshot } from "./contracts";
import { HttpSourceAdapter, type SourceAdapter } from "./source-adapter";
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
  sourceError: string | null = null;
  uploadingSource = false;
  deletingSourceId: string | null = null;
  readonly selectedSourceIds = new Set<string>();
  private readonly knownUsableIds = new Set<string>();

  private readonly listeners = new Set<StoreListener>();

  constructor(
    private readonly sessionAdapter: SessionAdapter = new HttpSessionAdapter(),
    private readonly sourceAdapter: SourceAdapter = new HttpSourceAdapter(),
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
      this.snapshot = await this.sessionAdapter.load(workspaceId);
      this.reconcileSelectedSources();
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

  async refresh(workspaceId: string): Promise<void> {
    try {
      this.snapshot = await this.sessionAdapter.load(workspaceId);
      this.reconcileSelectedSources();
      this.sourceError = null;
    } catch (error) {
      this.sourceError = error instanceof Error ? error.message : "Source 状态刷新失败。";
    } finally {
      this.notify();
    }
  }

  toggleSource(sourceId: string): void {
    const source = this.snapshot?.sources.find((item) => item.id === sourceId);
    if (!source?.evidenceUsable) {
      return;
    }
    if (this.selectedSourceIds.has(sourceId)) {
      this.selectedSourceIds.delete(sourceId);
    } else {
      this.selectedSourceIds.add(sourceId);
    }
    this.notify();
  }

  async uploadSource(workspaceId: string, file: File, chipPartNumber?: string): Promise<void> {
    this.uploadingSource = true;
    this.sourceError = null;
    this.notify();
    try {
      const source = await this.sourceAdapter.upload(workspaceId, file, chipPartNumber);
      await this.refresh(workspaceId);
      if (source.evidenceUsable) {
        this.selectedSourceIds.add(source.id);
      }
    } catch (error) {
      this.sourceError = error instanceof Error ? error.message : "Source 上传失败。";
    } finally {
      this.uploadingSource = false;
      this.notify();
    }
  }

  async retrySource(workspaceId: string, sourceId: string): Promise<void> {
    this.sourceError = null;
    try {
      await this.sourceAdapter.retry(workspaceId, sourceId);
      await this.refresh(workspaceId);
    } catch (error) {
      this.sourceError = error instanceof Error ? error.message : "Source 重试失败。";
      this.notify();
    }
  }

  async deleteSource(workspaceId: string, sourceId: string): Promise<void> {
    this.deletingSourceId = sourceId;
    this.sourceError = null;
    this.notify();
    try {
      await this.sourceAdapter.delete(workspaceId, sourceId);
      this.selectedSourceIds.delete(sourceId);
      if (this.snapshot) {
        this.snapshot = {
          ...this.snapshot,
          sources: this.snapshot.sources.filter((source) => source.id !== sourceId),
          workspace: {
            ...this.snapshot.workspace,
            sourceIds: this.snapshot.workspace.sourceIds.filter((id) => id !== sourceId),
          },
        };
      }
      await this.refresh(workspaceId);
    } catch (error) {
      this.sourceError = error instanceof Error ? error.message : "Source 删除失败。";
    } finally {
      this.deletingSourceId = null;
      this.notify();
    }
  }

  selectedSourceReferences() {
    return (this.snapshot?.sources ?? [])
      .filter(
        (source) =>
          this.selectedSourceIds.has(source.id) &&
          source.evidenceUsable &&
          source.parseRevisionId,
      )
      .map((source) => ({
        sourceId: source.id,
        parseRevisionId: source.parseRevisionId as string,
      }));
  }

  allUsableSourceReferences() {
    return (this.snapshot?.sources ?? [])
      .filter((source) => source.evidenceUsable && source.parseRevisionId)
      .map((source) => ({
        sourceId: source.id,
        parseRevisionId: source.parseRevisionId as string,
      }));
  }

  private reconcileSelectedSources(): void {
    const legalIds = new Set(
      (this.snapshot?.sources ?? [])
        .filter((source) => source.evidenceUsable)
        .map((source) => source.id),
    );
    // 首次变为可用的 source 自动勾选
    for (const id of legalIds) {
      if (!this.knownUsableIds.has(id)) {
        this.selectedSourceIds.add(id);
        this.knownUsableIds.add(id);
      }
    }
    for (const sourceId of this.selectedSourceIds) {
      if (!legalIds.has(sourceId)) {
        this.selectedSourceIds.delete(sourceId);
      }
    }
  }

  private notify(): void {
    for (const listener of this.listeners) {
      listener();
    }
  }
}
