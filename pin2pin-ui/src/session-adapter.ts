import { redirectToLoginIfUnauthorized } from "./auth-redirect";
import type {
  SourceStatus,
  WorkspaceLoadError,
  WorkspaceSnapshot,
} from "./contracts";

type RequestFn = (input: RequestInfo | URL, init?: RequestInit) => Promise<Response>;

export interface SessionAdapter {
  load(workspaceId: string): Promise<WorkspaceSnapshot>;
}

export class HttpSessionAdapter implements SessionAdapter {
  constructor(
    private readonly request: RequestFn = (input, init) => window.fetch(input, init),
  ) {}

  async load(workspaceId: string): Promise<WorkspaceSnapshot> {
    const response = await this.request(
      `/api/pin2pin/v2/workspaces/${encodeURIComponent(workspaceId)}`,
      { credentials: "same-origin" },
    );
    if (redirectToLoginIfUnauthorized(response)) {
      throw new WorkspaceLoadException({
        code: "authentication_required",
        message: "请先登录后再打开 Workspace。",
      });
    }
    const body: unknown = await response.json();
    if (!response.ok) {
      throw new WorkspaceLoadException(toLoadError(body, response.status));
    }
    return toWorkspaceSnapshot(body);
  }
}

export class WorkspaceLoadException extends Error {
  constructor(readonly detail: WorkspaceLoadError) {
    super(detail.message);
    this.name = "WorkspaceLoadException";
  }
}

function toWorkspaceSnapshot(value: unknown): WorkspaceSnapshot {
  if (
    !isObject(value) ||
    value.contractVersion !== "2026-07-28" ||
    !isWorkspace(value.workspace) ||
    !isSourceArray(value.sources) ||
    !isMessageArray(value.messages) ||
    !isReportArtifactArray(value.reportArtifacts)
  ) {
    throw new Error("Workspace snapshot contract is invalid.");
  }
  return value as unknown as WorkspaceSnapshot;
}

function isWorkspace(value: unknown): boolean {
  return (
    isObject(value) &&
    typeof value.id === "string" &&
    typeof value.sessionId === "number" &&
    typeof value.title === "string" &&
    isStringArray(value.sourceIds) &&
    (value.activeReportArtifactId === null || typeof value.activeReportArtifactId === "string")
  );
}

function isSourceArray(value: unknown): boolean {
  const statuses: SourceStatus[] = ["uploading", "parsing", "ready", "degraded", "failed"];
  return (
    Array.isArray(value) &&
    value.every(
      (source) =>
        isObject(source) &&
        typeof source.id === "string" &&
        typeof source.fileName === "string" &&
        typeof source.chipPartNumber === "string" &&
        typeof source.status === "string" &&
        statuses.includes(source.status as SourceStatus) &&
        (source.parseRevisionId === null || typeof source.parseRevisionId === "string") &&
        typeof source.evidenceUsable === "boolean" &&
        (source.warningCode === null || typeof source.warningCode === "string") &&
        (source.errorCode === null || typeof source.errorCode === "string"),
    )
  );
}

function isMessageArray(value: unknown): boolean {
  return (
    Array.isArray(value) &&
    value.every(
      (message) =>
        isObject(message) &&
        typeof message.id === "string" &&
        typeof message.role === "string" &&
        typeof message.content === "string",
    )
  );
}

function isReportArtifactArray(value: unknown): boolean {
  return (
    Array.isArray(value) &&
    value.every(
      (artifact) =>
        isObject(artifact) &&
        typeof artifact.id === "string" &&
        typeof artifact.title === "string" &&
        typeof artifact.status === "string",
    )
  );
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

function isStringArray(value: unknown): value is string[] {
  return Array.isArray(value) && value.every((item) => typeof item === "string");
}

function isObject(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null;
}
