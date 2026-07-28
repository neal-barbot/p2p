export type SourceStatus = "uploading" | "parsing" | "ready" | "degraded" | "failed";

export interface WorkspaceSnapshot {
  contractVersion: "2026-07-27";
  workspace: {
    id: string;
    title: string;
    sourceIds: string[];
    activeReportArtifactId: string | null;
  };
  sources: Array<{
    id: string;
    fileName: string;
    status: SourceStatus;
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

export interface WorkspaceLoadError {
  code: string;
  message: string;
}
