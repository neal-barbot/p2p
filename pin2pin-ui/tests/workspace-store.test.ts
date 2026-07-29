import { describe, expect, it, vi } from "vitest";
import { HttpSessionAdapter } from "../src/session-adapter";
import { WorkspaceStore } from "../src/workspace-store";

describe("WorkspaceStore", () => {
  it("loads the authorized snapshot by stable Workspace id", async () => {
    const request = vi.fn(async (input: RequestInfo | URL) => {
      expect(String(input)).toBe("/api/pin2pin/v2/workspaces/ws_nssine");
      return new Response(
        JSON.stringify({
          contractVersion: "2026-07-28",
          workspace: {
            id: "ws_nssine",
            sessionId: 17,
            title: "Pin2Pin comparison study",
            sourceIds: ["src_17"],
            activeReportArtifactId: null,
          },
          sources: [
            {
              id: "src_17",
              fileName: "datasheet.pdf",
              chipPartNumber: "NS800RT",
              status: "ready",
              parseRevisionId: "docling:abc",
              evidenceUsable: true,
              warningCode: null,
              errorCode: null,
            },
          ],
          messages: [],
          reportArtifacts: [],
        }),
        { status: 200, headers: { "content-type": "application/json" } },
      );
    });
    const store = new WorkspaceStore(new HttpSessionAdapter(request));

    await store.load("ws_nssine");

    expect(store.status).toBe("ready");
    expect(store.snapshot?.workspace.id).toBe("ws_nssine");
    expect(store.snapshot?.sources[0]?.id).toBe("src_17");
    expect(request).toHaveBeenCalledOnce();
  });

  it("keeps an authorization error separate from Workspace content", async () => {
    const store = new WorkspaceStore(
      new HttpSessionAdapter(async () =>
        new Response(
          JSON.stringify({
            code: "workspace_forbidden",
            message: "你没有访问此 Workspace 的权限。",
          }),
          { status: 403, headers: { "content-type": "application/json" } },
        ),
      ),
    );

    await store.load("ws_private");

    expect(store.status).toBe("error");
    expect(store.snapshot).toBeNull();
    expect(store.error?.code).toBe("workspace_forbidden");
  });

  it("rejects an invalid nested Source contract", async () => {
    const store = new WorkspaceStore(
      new HttpSessionAdapter(async () =>
        new Response(
          JSON.stringify({
            contractVersion: "2026-07-28",
            workspace: {
              id: "ws_nssine",
              sessionId: 17,
              title: "Study",
              sourceIds: ["src_17"],
              activeReportArtifactId: null,
            },
            sources: [{
              id: "src_17",
              fileName: "datasheet.pdf",
              chipPartNumber: "",
              status: "secret",
              parseRevisionId: null,
              evidenceUsable: false,
              warningCode: null,
              errorCode: null,
            }],
            messages: [],
            reportArtifacts: [],
          }),
          { status: 200, headers: { "content-type": "application/json" } },
        ),
      ),
    );

    await store.load("ws_nssine");

    expect(store.status).toBe("error");
    expect(store.snapshot).toBeNull();
    expect(store.error?.code).toBe("workspace_unavailable");
  });

  it("deletes a source and clears the local selection", async () => {
    const request = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input);
      if (url.endsWith("/sources/src_17") && init?.method === "DELETE") {
        return new Response(null, { status: 204 });
      }
      return new Response(
        JSON.stringify({
          contractVersion: "2026-07-28",
          workspace: {
            id: "ws_nssine",
            sessionId: 17,
            title: "Pin2Pin comparison study",
            sourceIds: [],
            activeReportArtifactId: null,
          },
          sources: [],
          messages: [],
          reportArtifacts: [],
        }),
        { status: 200, headers: { "content-type": "application/json" } },
      );
    });
    const store = new WorkspaceStore(
      new HttpSessionAdapter(request),
      {
        upload: vi.fn(),
        retry: vi.fn(),
        delete: async () => {
          await request("/api/pin2pin/v2/workspaces/ws_nssine/sources/src_17", {
            method: "DELETE",
            credentials: "same-origin",
          });
        },
      },
    );
    store.snapshot = {
      contractVersion: "2026-07-28",
      workspace: {
        id: "ws_nssine",
        sessionId: 17,
        title: "Pin2Pin comparison study",
        sourceIds: ["src_17"],
        activeReportArtifactId: null,
      },
      sources: [
        {
          id: "src_17",
          fileName: "datasheet.pdf",
          chipPartNumber: "NS800RT",
          status: "ready",
          parseRevisionId: "docling:abc",
          evidenceUsable: true,
          warningCode: null,
          errorCode: null,
        },
      ],
      messages: [],
      reportArtifacts: [],
    };
    store.status = "ready";
    store.selectedSourceIds.add("src_17");

    await store.deleteSource("ws_nssine", "src_17");

    expect(store.selectedSourceIds.has("src_17")).toBe(false);
    expect(store.snapshot?.sources).toEqual([]);
    expect(store.deletingSourceId).toBeNull();
  });
});
