import type { WorkspaceSource } from "./contracts";

type RequestFn = (input: RequestInfo | URL, init?: RequestInit) => Promise<Response>;

export interface SourceAdapter {
  upload(workspaceId: string, file: File, chipPartNumber?: string): Promise<WorkspaceSource>;
  retry(workspaceId: string, sourceId: string): Promise<WorkspaceSource>;
}

export class HttpSourceAdapter implements SourceAdapter {
  constructor(
    private readonly request: RequestFn = (input, init) => window.fetch(input, init),
  ) {}

  async upload(workspaceId: string, file: File, chipPartNumber?: string): Promise<WorkspaceSource> {
    const body = new FormData();
    body.append("file", file);
    if (chipPartNumber?.trim()) {
      body.append("chipPartNumber", chipPartNumber.trim());
    }
    return this.readSource(
      await this.request(
        `/api/pin2pin/v2/workspaces/${encodeURIComponent(workspaceId)}/sources`,
        { method: "POST", credentials: "same-origin", body },
      ),
    );
  }

  async retry(workspaceId: string, sourceId: string): Promise<WorkspaceSource> {
    return this.readSource(
      await this.request(
        `/api/pin2pin/v2/workspaces/${encodeURIComponent(workspaceId)}/sources/${encodeURIComponent(sourceId)}/retry`,
        { method: "POST", credentials: "same-origin" },
      ),
    );
  }

  private async readSource(response: Response): Promise<WorkspaceSource> {
    const body: unknown = await response.json();
    if (!response.ok || !isWorkspaceSource(body)) {
      const message =
        isObject(body) && typeof body.message === "string" ? body.message : "Source 操作失败。";
      throw new Error(message);
    }
    return body;
  }
}

function isWorkspaceSource(value: unknown): value is WorkspaceSource {
  return (
    isObject(value) &&
    typeof value.id === "string" &&
    typeof value.fileName === "string" &&
    typeof value.chipPartNumber === "string" &&
    ["uploading", "parsing", "ready", "degraded", "failed"].includes(String(value.status)) &&
    (value.parseRevisionId === null || typeof value.parseRevisionId === "string") &&
    typeof value.evidenceUsable === "boolean"
  );
}

function isObject(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null;
}
