export type SourceStatus = "uploading" | "parsing" | "ready" | "degraded" | "failed";

export interface WorkspaceSnapshot {
  contractVersion: "2026-07-28";
  workspace: {
    id: string;
    sessionId: number;
    title: string;
    sourceIds: string[];
    activeReportArtifactId: string | null;
  };
  sources: Array<{
    id: string;
    fileName: string;
    chipPartNumber: string;
    status: SourceStatus;
    parseRevisionId: string | null;
    evidenceUsable: boolean;
    warningCode: string | null;
    errorCode: string | null;
  }>;
  messages: Array<{
    id: string;
    role: string;
    content: string;
  }>;
  reportArtifacts: Array<{
    id: string;
    title: string;
    status: string;
  }>;
}

export type WorkspaceSource = WorkspaceSnapshot["sources"][number];

export interface SourceReference {
  sourceId: string;
  parseRevisionId: string;
}

export interface StreamTraceEvent {
  toolName?: string;
  phase?: string;
  summary?: string;
  [key: string]: unknown;
}

export interface WorkspaceLoadError {
  code: string;
  message: string;
}
