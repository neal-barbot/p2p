import { Agent, type AgentMessage, type StreamFn } from "@mariozechner/pi-agent-core";
import {
  createAssistantMessageEventStream,
  getModel,
  type AssistantMessage,
  type Context,
} from "@mariozechner/pi-ai";
import { AgentInterface, ArtifactsPanel } from "@mariozechner/pi-web-ui";
import { getAppStorage } from "@mariozechner/pi-web-ui";
import { redirectToLoginIfUnauthorized } from "./auth-redirect";
import type {
  SourceReference,
  StreamTraceEvent,
  WorkspaceSnapshot,
} from "./contracts";
import {
  IncrementalReportMarkdown,
  normalizeReportMarkdown,
} from "./report-markdown";
import { isPin2PinComparisonIntent } from "./request-intent";
import { createRequestId } from "./request-id";

interface AdapterCallbacks {
  selectedSources: () => SourceReference[];
  allSources: () => SourceReference[];
  onTrace?: (event: StreamTraceEvent) => void;
  onReport?: (report: unknown, markdown: string) => void;
}

type RequestMode = "question" | "comparison";

interface LegacyStreamEvent {
  type?: string;
  content?: string;
  finished?: boolean;
}

export class P2pAgentAdapter {
  private workspaceId = "";
  private nextMode: RequestMode = "question";
  private syncedWorkspaceId = "";
  private readonly callbacks: AdapterCallbacks;
  private readonly agent: Agent;
  private readonly conversation: AgentInterface;

  constructor(callbacks: AdapterCallbacks) {
    this.callbacks = callbacks;
    this.agent = new Agent({
      initialState: {
        systemPrompt: "Pin2Pin Workspace conversation is controlled by the Spring adapter.",
        model: getModel("openai", "gpt-4o-mini"),
        thinkingLevel: "off",
        messages: [],
        tools: [],
      },
      streamFn: this.streamFromSpring,
    });
    this.conversation = this.buildConversation();
  }

  setWorkspace(workspaceId: string, snapshot: WorkspaceSnapshot): void {
    this.workspaceId = workspaceId;
    this.agent.sessionId = workspaceId;
    if (this.syncedWorkspaceId === workspaceId) {
      return;
    }
    this.agent.replaceMessages(snapshot.messages.flatMap((message) => toAgentMessage(message)));
    this.syncedWorkspaceId = workspaceId;
  }

  createConversation(): AgentInterface {
    return this.conversation;
  }

  async startComparison(prompt = "请生成所选芯片的 Pin2Pin 对比报告。"): Promise<void> {
    if (this.callbacks.selectedSources().length < 2) {
      throw new Error("请至少选择两份可用的 Source。");
    }
    this.nextMode = "comparison";
    try {
      await this.conversation.sendMessage(prompt);
    } finally {
      this.nextMode = "question";
    }
  }

  createArtifactsPanel(): ArtifactsPanel {
    const panel = new ArtifactsPanel();
    panel.agent = this.agent;
    panel.setAttribute("aria-label", "Pi artifacts panel");
    return panel;
  }

  get isStreaming(): boolean {
    return this.agent.state.isStreaming;
  }

  private buildConversation(): AgentInterface {
    const component = new AgentInterface();
    component.session = this.agent;
    component.enableAttachments = false;
    component.enableModelSelector = false;
    component.enableThinkingSelector = false;
    component.onApiKeyRequired = async (provider) => {
      // Pi Web UI 需要浏览器侧 provider key；这里只保存服务端托管的非密钥标记。
      await getAppStorage().providerKeys.set(provider, "server-managed");
      return true;
    };
    component.setAttribute("aria-label", "Pi conversation");
    return component;
  }

  private readonly streamFromSpring: StreamFn = (model, context, options) => {
    const stream = createAssistantMessageEventStream();
    const output = emptyAssistantMessage(model.api, model.provider, model.id);
    const mode = this.nextMode;
    this.nextMode = "question";

    void this.pumpSpringStream(mode, context, output, stream, options?.signal);
    return stream;
  };

  private async pumpSpringStream(
    mode: RequestMode,
    context: Context,
    output: AssistantMessage,
    stream: ReturnType<typeof createAssistantMessageEventStream>,
    signal?: AbortSignal,
  ): Promise<void> {
    try {
      if (!this.workspaceId) {
        throw new Error("Workspace 尚未载入。");
      }
      const prompt = latestUserText(context);
      const selectedSources = this.callbacks.selectedSources();
      const effectiveMode =
        mode === "question" &&
        selectedSources.length >= 2 &&
        isPin2PinComparisonIntent(prompt)
          ? "comparison"
          : mode;
      // Q&A 模式下，若用户未手动勾选，自动使用全部可用 source 作为上下文
      const sourcesForRequest =
        effectiveMode === "comparison"
          ? selectedSources
          : selectedSources.length > 0
            ? selectedSources
            : this.callbacks.allSources();
      const endpoint =
        effectiveMode === "comparison"
          ? `/api/pin2pin/v2/workspaces/${encodeURIComponent(this.workspaceId)}/comparisons/stream`
          : `/api/pin2pin/v2/workspaces/${encodeURIComponent(this.workspaceId)}/questions/stream`;
      const body =
        effectiveMode === "comparison"
          ? {
              requestId: createRequestId(),
              prompt,
              sources: sourcesForRequest,
              language: "zh",
              modelName: "deepseek-v4-flash",
            }
          : {
              requestId: createRequestId(),
              question: prompt,
              sources: sourcesForRequest,
              language: "zh",
              modelName: "deepseek-v4-flash",
            };

      const response = await fetch(endpoint, {
        method: "POST",
        credentials: "same-origin",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(body),
        signal,
      });
      if (redirectToLoginIfUnauthorized(response)) {
        throw new Error("请先登录后再发送请求。");
      }
      if (!response.ok || !response.body) {
        throw new Error((await response.text()) || `Agent 请求失败（${response.status}）。`);
      }

      stream.push({ type: "start", partial: output });
      stream.push({ type: "text_start", contentIndex: 0, partial: output });
      let rawMarkdown = "";
      const markdownStream = new IncrementalReportMarkdown();
      let completed = false;
      for await (const event of readJsonSse(response.body)) {
        if (event.type === "message" || event.type === "text_delta") {
          const delta = event.content ?? "";
          if (delta) {
            rawMarkdown += delta;
            const renderedDelta = markdownStream.push(delta);
            if (renderedDelta) {
              output.content = [{ type: "text", text: markdownStream.content }];
              stream.push({
                type: "text_delta",
                contentIndex: 0,
                delta: renderedDelta,
                partial: output,
              });
            }
          }
        } else if (event.type === "replace" && event.content != null) {
          const replacement = event.content;
          const delta = replacement.startsWith(rawMarkdown)
            ? replacement.slice(rawMarkdown.length)
            : `\n\n${replacement}`;
          rawMarkdown = replacement.startsWith(rawMarkdown)
            ? replacement
            : `${rawMarkdown}\n\n${replacement}`;
          const renderedDelta = markdownStream.push(delta);
          if (renderedDelta) {
            output.content = [{ type: "text", text: markdownStream.content }];
            stream.push({
              type: "text_delta",
              contentIndex: 0,
              delta: renderedDelta,
              partial: output,
            });
          }
        } else if (event.type === "tool" && event.content) {
          this.callbacks.onTrace?.(safeJson(event.content));
        } else if (event.type === "citation" && event.content) {
          this.callbacks.onTrace?.({ phase: "citation", ...safeJson(event.content) });
        } else if (event.type === "report_model" && event.content) {
          this.callbacks.onReport?.(parseJson(event.content), rawMarkdown);
        } else if (event.type === "error") {
          throw new Error(event.content || "Agent 执行失败。");
        } else if (event.type === "done") {
          completed = true;
        }
      }
      if (!completed) {
        throw new Error("Agent 流在完成事件前中断，请重试。");
      }

      const finalDelta = markdownStream.finish();
      if (finalDelta) {
        output.content = [{ type: "text", text: markdownStream.content }];
        stream.push({
          type: "text_delta",
          contentIndex: 0,
          delta: finalDelta,
          partial: output,
        });
      }
      const markdown = markdownStream.content;
      output.stopReason = "stop";
      output.content = [{ type: "text", text: markdown }];
      stream.push({ type: "text_end", contentIndex: 0, content: markdown, partial: output });
      stream.push({ type: "done", reason: "stop", message: output });
      stream.end();
    } catch (error) {
      output.stopReason = signal?.aborted ? "aborted" : "error";
      output.errorMessage = error instanceof Error ? error.message : "Agent 请求失败。";
      stream.push({ type: "error", reason: output.stopReason, error: output });
      stream.end();
    }
  }
}

function emptyAssistantMessage(
  api: AssistantMessage["api"],
  provider: AssistantMessage["provider"],
  model: string,
): AssistantMessage {
  return {
    role: "assistant",
    content: [{ type: "text", text: "" }],
    api,
    provider,
    model,
    usage: {
      input: 0,
      output: 0,
      cacheRead: 0,
      cacheWrite: 0,
      totalTokens: 0,
      cost: { input: 0, output: 0, cacheRead: 0, cacheWrite: 0, total: 0 },
    },
    stopReason: "stop",
    timestamp: Date.now(),
  };
}

function latestUserText(context: Context): string {
  const message = [...context.messages].reverse().find((item) => item.role === "user");
  if (!message || message.role !== "user") {
    return "";
  }
  if (typeof message.content === "string") {
    return message.content;
  }
  return message.content
    .filter((item) => item.type === "text")
    .map((item) => item.text)
    .join("\n");
}

function toAgentMessage(message: WorkspaceSnapshot["messages"][number]): AgentMessage[] {
  if (message.role === "user") {
    return [{ role: "user", content: message.content, timestamp: Date.now() }];
  }
  if (message.role === "assistant") {
    return [
      {
        ...emptyAssistantMessage("openai-completions", "openai", "deepseek-v4-flash"),
        content: [{ type: "text", text: normalizeReportMarkdown(message.content) }],
      },
    ];
  }
  return [];
}

async function* readJsonSse(stream: ReadableStream<Uint8Array>): AsyncGenerator<LegacyStreamEvent> {
  const reader = stream.getReader();
  const decoder = new TextDecoder();
  let buffer = "";
  try {
    while (true) {
      const { done, value } = await reader.read();
      if (done) {
        break;
      }
      buffer += decoder.decode(value, { stream: true }).replace(/\r\n/g, "\n");
      let boundary = buffer.indexOf("\n\n");
      while (boundary >= 0) {
        const frame = buffer.slice(0, boundary);
        buffer = buffer.slice(boundary + 2);
        const parsed = parseSseFrame(frame);
        if (parsed) {
          yield parsed;
        }
        boundary = buffer.indexOf("\n\n");
      }
    }
    buffer += decoder.decode();
    const parsed = parseSseFrame(buffer);
    if (parsed) {
      yield parsed;
    }
  } finally {
    reader.releaseLock();
  }
}

function parseSseFrame(frame: string): LegacyStreamEvent | null {
  const payload = frame
    .split("\n")
    .map((line) => (line.startsWith("data:") ? line.slice(5).trimStart() : line.trim()))
    .filter(Boolean)
    .join("");
  if (!payload || payload === "[DONE]") {
    return null;
  }
  const value: unknown = JSON.parse(payload);
  return isObject(value) ? (value as LegacyStreamEvent) : null;
}

function safeJson(value: string): StreamTraceEvent {
  try {
    const parsed: unknown = JSON.parse(value);
    return isObject(parsed) ? parsed : { summary: value };
  } catch {
    return { summary: value };
  }
}

function parseJson(value: string): unknown {
  try {
    return JSON.parse(value) as unknown;
  } catch {
    return value;
  }
}

function isObject(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null;
}
