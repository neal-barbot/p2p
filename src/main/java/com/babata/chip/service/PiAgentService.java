package com.babata.chip.service;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Thin wrapper around the pi CLI (--mode json) for chip compare / QA extensions.
 */
@Service
public class PiAgentService {
    private static final Logger log = LoggerFactory.getLogger(PiAgentService.class);

    @Value("${chip.compare.pi.command:/usr/local/bin/pi}")
    private String piCommand;

    @Value("${chip.compare.pi.timeout-seconds:280}")
    private Integer timeoutSeconds;

    @Value("${chip.compare.pi.workdir:/home/chip}")
    private String workDir;

    @Value("${chip.compare.pi.provider:deepseek}")
    private String provider;

    @Value("${chip.compare.pi.default-model:deepseek-v4-flash}")
    private String defaultModel;

    /** 逗号分隔的模型白名单，空 = 不校验。用户传非法模型直接报错，不进 pi 也不计熔断 */
    @Value("${chip.compare.pi.allowed-models:}")
    private String allowedModels;

    @Value("${chip.compare.pi.max-concurrent:4}")
    private Integer maxConcurrent;

    @Value("${chip.compare.pi.acquire-timeout-ms:3000}")
    private Long acquireTimeoutMs;

    /** pi 进程并发上限，防止突发流量 fork 过多 node 进程打爆内存 */
    private volatile java.util.concurrent.Semaphore piSemaphore;

    @jakarta.annotation.PostConstruct
    void initSemaphore() {
        piSemaphore = new java.util.concurrent.Semaphore(Math.max(1, maxConcurrent));
    }

    /** pi 可用性探测缓存与熔断状态 */
    private static final long AVAILABILITY_CACHE_MS = 60_000L;
    private static final long CIRCUIT_BREAK_MS = 5 * 60_000L;
    private static final int CIRCUIT_BREAK_THRESHOLD = 3;
    private volatile long lastAvailabilityCheckMs = 0L;
    private volatile boolean lastAvailability = false;
    private final java.util.concurrent.atomic.AtomicInteger consecutiveFailures =
            new java.util.concurrent.atomic.AtomicInteger(0);
    private volatile long circuitOpenUntilMs = 0L;

    /**
     * 启动后异步探测一次 pi 可用性，避免首个请求的可用性检查阻塞，并在日志中明确运行模式。
     */
    @EventListener(ApplicationReadyEvent.class)
    public void warmup() {
        CompletableFuture.runAsync(() -> {
            boolean available = isAvailableCached();
            log.info("pi warmup done, available={} (command={})", available, piCommand);
        });
    }

    /**
     * pi 是否可用（带 60s 缓存 + 连续失败熔断）。失败熔断期间直接返回 false，
     * 避免每次请求白 fork 一个进程。
     */
    public boolean isAvailableCached() {
        long now = System.currentTimeMillis();
        if (now < circuitOpenUntilMs) {
            return false;
        }
        if (now - lastAvailabilityCheckMs < AVAILABILITY_CACHE_MS) {
            return lastAvailability;
        }
        synchronized (this) {
            if (now - lastAvailabilityCheckMs < AVAILABILITY_CACHE_MS) {
                return lastAvailability;
            }
            lastAvailability = isAvailable();
            lastAvailabilityCheckMs = System.currentTimeMillis();
            if (!lastAvailability) {
                log.warn("pi unavailable, fallback to direct LLM call");
            }
            return lastAvailability;
        }
    }

    private void recordPiSuccess() {
        consecutiveFailures.set(0);
    }

    private void recordPiFailure() {
        int failures = consecutiveFailures.incrementAndGet();
        if (failures >= CIRCUIT_BREAK_THRESHOLD) {
            circuitOpenUntilMs = System.currentTimeMillis() + CIRCUIT_BREAK_MS;
            consecutiveFailures.set(0);
            // 熔断后强制下次重新探测
            lastAvailabilityCheckMs = 0L;
            log.warn("pi circuit breaker open for {} ms after {} consecutive failures",
                    CIRCUIT_BREAK_MS, failures);
        }
    }

    public boolean isAvailable() {
        try {
            ProcessBuilder pb = new ProcessBuilder(piCommand, "--version");
            pb.redirectErrorStream(true);
            Process p = pb.start();
            boolean finished = p.waitFor(5, TimeUnit.SECONDS);
            if (!finished) {
                p.destroyForcibly();
                return false;
            }
            return p.exitValue() == 0;
        } catch (Exception e) {
            log.debug("pi not available: {}", e.getMessage());
            return false;
        }
    }

    /**
     * Run pi with an extension and stream assistant text deltas.
     *
     * @return full assistant text
     */
    public String runStreaming(String extensionPath, String prompt, String model,
                               Consumer<String> onDelta) throws Exception {
        return runStreaming(extensionPath, prompt, model, onDelta, null);
    }

    /**
     * Run pi with an extension and stream assistant text deltas.
     *
     * @param contextFiles 可选的上下文文件（如 datasheet 原文），写入临时目录并把路径清单
     *                     追加到 prompt 末尾，供扩展工具通过 path 参数按需读取，
     *                     避免模型把全文复制进工具参数导致 token 翻倍
     * @return full assistant text
     */
    public String runStreaming(String extensionPath, String prompt, String model,
                               Consumer<String> onDelta, Map<String, String> contextFiles) throws Exception {
        return runStreaming(extensionPath, prompt, model, onDelta, contextFiles, null);
    }

    /**
     * @param onEvent 可选：转发 pi 原始事件子集（tool_execution_start/end 等），供前端步骤流展示
     */
    public String runStreaming(String extensionPath, String prompt, String model,
                               Consumer<String> onDelta, Map<String, String> contextFiles,
                               Consumer<JSONObject> onEvent) throws Exception {
        return runStreamingWithResult(List.of(extensionPath), prompt, model, onDelta, contextFiles, onEvent, null)
                .getReport();
    }

    /**
     * 完整版：多扩展文件 + 可选尾部标记捕获（trace_index 等机器可读尾段）。
     *
     * @param extensionPaths 扩展文件列表，逐个以 --extension 传入
     * @param tailMarker     可选尾部标记（如 ---TRACE-INDEX---）：流中检出后停止下发给用户，
     *                       标记之后的内容进入 {@link PiRunResult#getTraceJson()}；
     *                       传 null 时不过滤（QA 路径行为不变）
     */
    public PiRunResult runStreamingWithResult(List<String> extensionPaths, String prompt, String model,
                                              Consumer<String> onDelta, Map<String, String> contextFiles,
                                              Consumer<JSONObject> onEvent, String tailMarker) throws Exception {
        if (StringUtils.isBlank(prompt)) {
            throw new IllegalArgumentException("prompt is blank");
        }
        if (extensionPaths == null || extensionPaths.isEmpty()
                || extensionPaths.stream().anyMatch(StringUtils::isBlank)) {
            throw new IllegalArgumentException("extensionPaths is blank");
        }
        String useModel = StringUtils.defaultIfBlank(model, defaultModel);
        // 白名单与并发检查在熔断统计之前：这两类失败是用户输入/限流问题，不是 pi 基础设施故障
        assertModelAllowed(useModel);
        if (!piSemaphore.tryAcquire(acquireTimeoutMs, TimeUnit.MILLISECONDS)) {
            throw new PiBusyException("pi busy, max-concurrent=" + maxConcurrent);
        }

        Path promptFile = Files.createTempFile("pi-prompt-", ".txt");
        Path contextDir = null;
        boolean success = false;
        try {
            String effectivePrompt = prompt;
            if (contextFiles != null && !contextFiles.isEmpty()) {
                contextDir = Files.createTempDirectory("pi-ctx-");
                StringBuilder manifest = new StringBuilder(
                        "\n\n# 上下文文件\n以下内容已存为本地文件。请用 datasheet_ls / datasheet_grep / datasheet_read 按需查阅，禁止把文件全文复制进工具参数。\n");
                StringBuilder manifestJson = new StringBuilder("{\"files\":[");
                int i = 0;
                for (Map.Entry<String, String> entry : contextFiles.entrySet()) {
                    Path f = contextDir.resolve("ctx-" + (++i) + ".md");
                    Files.writeString(f, entry.getValue() == null ? "" : entry.getValue(), StandardCharsets.UTF_8);
                    String abs = f.toAbsolutePath().toString();
                    manifest.append("- ").append(entry.getKey()).append("：").append(abs).append("\n");
                    if (i > 1) {
                        manifestJson.append(',');
                    }
                    // Escape for JSON
                    String chipJson = entry.getKey().replace("\\", "\\\\").replace("\"", "\\\"");
                    String pathJson = abs.replace("\\", "\\\\").replace("\"", "\\\"");
                    manifestJson.append("{\"chip\":\"").append(chipJson)
                            .append("\",\"label\":\"").append(chipJson)
                            .append("\",\"path\":\"").append(pathJson).append("\"}");
                }
                manifestJson.append("]}");
                Files.writeString(contextDir.resolve("manifest.json"), manifestJson.toString(), StandardCharsets.UTF_8);
                manifest.append("上下文目录：").append(contextDir.toAbsolutePath()).append("\n");
                manifest.append("文件路径已给出：请直接 datasheet_grep / datasheet_read，跳过 datasheet_ls。\n");
                effectivePrompt = prompt + manifest;
            }
            Files.writeString(promptFile, effectivePrompt, StandardCharsets.UTF_8);

            List<String> command = new ArrayList<>();
            command.add(piCommand);
            command.add("--provider");
            command.add(provider);
            command.add("--model");
            command.add(useModel);
            command.add("--thinking");
            command.add("off");
            command.add("--mode");
            command.add("json");
            command.add("-p");
            command.add("--no-session");
            command.add("--no-builtin-tools");
            // Prevent auto-discovery of project .pi/extensions (tool name conflicts / interactive prompts)
            command.add("--no-extensions");
            for (String ext : extensionPaths) {
                command.add("--extension");
                command.add(ext);
            }
            command.add("@" + promptFile.toAbsolutePath());

            ProcessBuilder pb = new ProcessBuilder(command);
            pb.directory(Path.of(workDir).toFile());
            pb.redirectErrorStream(false);
            // Avoid hang when pi waits on an open stdin pipe (Java default)
            pb.redirectInput(ProcessBuilder.Redirect.from(Path.of("/dev/null").toFile()));
            // Ensure DeepSeek key is visible even if systemd env is incomplete
            if (StringUtils.isBlank(pb.environment().get("DEEPSEEK_API_KEY"))) {
                String key = System.getenv("DEEPSEEK_API_KEY");
                if (StringUtils.isNotBlank(key)) {
                    pb.environment().put("DEEPSEEK_API_KEY", key);
                }
            }
            // Prefer service workdir auth if present
            pb.environment().putIfAbsent("HOME", "/root");
            if (contextDir != null) {
                pb.environment().put("PI_DATASHEET_CTX_DIR", contextDir.toAbsolutePath().toString());
            }

            log.info("pi start cmd={} extensions={} model={} promptChars={}",
                    piCommand, extensionPaths, useModel, prompt.length());

            Process process = pb.start();
            StringBuilder stdout = new StringBuilder();
            StringBuilder stderr = new StringBuilder();
            StringBuilder assistantText = new StringBuilder();
            StringBuilder streamedReport = new StringBuilder();
            int[] usageHolder = {0, 0};
            ReportStreamFilter filter = new ReportStreamFilter(delta -> {
                streamedReport.append(delta);
                if (onDelta != null) {
                    try {
                        onDelta.accept(delta);
                    } catch (Exception e) {
                        log.warn("onDelta failed", e);
                    }
                }
            }, tailMarker);

            Thread outThread = new Thread(
                    () -> readStdout(process, stdout, assistantText, filter, onEvent, usageHolder), "pi-stdout");
            Thread errThread = new Thread(() -> readStderr(process, stderr), "pi-stderr");
            outThread.start();
            errThread.start();

            boolean finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                throw new IllegalStateException("pi command timeout after " + timeoutSeconds + " seconds");
            }
            outThread.join(Duration.ofSeconds(5).toMillis());
            errThread.join(Duration.ofSeconds(2).toMillis());
            filter.flush();

            int exitCode = process.exitValue();
            if (exitCode != 0) {
                throw new IllegalStateException("pi exit=" + exitCode + " stderr=" + truncate(stderr.toString(), 2000));
            }
            String raw = streamedReport.length() > 0 ? streamedReport.toString()
                    : (assistantText.length() > 0 ? assistantText.toString() : stdout.toString());
            raw = stripFileEcho(raw);
            String traceJson = filter.getTraceJson();
            if (tailMarker != null) {
                // 兜底：流过滤未生效时（如全文走 assistantText 回退），从原文截尾
                int idx = raw.lastIndexOf(tailMarker);
                if (idx >= 0) {
                    if (StringUtils.isBlank(traceJson)) {
                        traceJson = raw.substring(idx + tailMarker.length());
                    }
                    raw = raw.substring(0, idx);
                }
            }
            if (StringUtils.isBlank(raw)) {
                throw new IllegalStateException("pi returned empty output; stderr=" + truncate(stderr.toString(), 1000));
            }
            PiRunResult result = new PiRunResult();
            result.setReport(raw.trim());
            result.setTraceJson(StringUtils.isBlank(traceJson) ? null : traceJson.trim());
            result.setInputTokens(usageHolder[0]);
            result.setOutputTokens(usageHolder[1]);
            success = true;
            return result;
        } finally {
            piSemaphore.release();
            if (success) {
                recordPiSuccess();
            } else {
                recordPiFailure();
            }
            try {
                Files.deleteIfExists(promptFile);
            } catch (Exception ignore) {
            }
            if (contextDir != null) {
                deleteRecursively(contextDir);
            }
        }
    }

    /** pi 并发占满（{@code acquire-timeout-ms} 内未拿到信号量），调用方应视同 pi 不可用走回退，不计熔断 */
    public static class PiBusyException extends Exception {
        public PiBusyException(String message) {
            super(message);
        }
    }

    /** pi 一次运行的完整结果：报告正文 + 可选尾部机器段（trace_index）+ token 用量 */
    public static class PiRunResult {
        private String report;
        private String traceJson;
        private int inputTokens;
        private int outputTokens;

        public String getReport() {
            return report;
        }

        public void setReport(String report) {
            this.report = report;
        }

        public String getTraceJson() {
            return traceJson;
        }

        public void setTraceJson(String traceJson) {
            this.traceJson = traceJson;
        }

        public int getInputTokens() {
            return inputTokens;
        }

        public void setInputTokens(int inputTokens) {
            this.inputTokens = inputTokens;
        }

        public int getOutputTokens() {
            return outputTokens;
        }

        public void setOutputTokens(int outputTokens) {
            this.outputTokens = outputTokens;
        }
    }

    private void assertModelAllowed(String model) {
        if (StringUtils.isBlank(allowedModels) || StringUtils.isBlank(model)) {
            return;
        }
        for (String allowed : allowedModels.split(",")) {
            if (allowed.trim().equalsIgnoreCase(model.trim())) {
                return;
            }
        }
        throw new IllegalArgumentException("model not allowed: " + model);
    }

    private static void deleteRecursively(Path dir) {
        try (java.util.stream.Stream<Path> walk = Files.walk(dir)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (Exception ignore) {
                }
            });
        } catch (Exception ignore) {
        }
    }

    /**
     * Prefer report_markdown from a trailing/embedded JSON object; otherwise return raw text.
     */
    public String extractReportMarkdown(String rawOutput) {
        if (StringUtils.isBlank(rawOutput)) {
            return "";
        }
        String cleaned = rawOutput
                .replaceAll("```json\\s*", "")
                .replaceAll("```", "")
                .trim();
        try {
            JSONObject root = JSON.parseObject(cleaned);
            if (root != null && StringUtils.isNotBlank(root.getString("report_markdown"))) {
                return root.getString("report_markdown");
            }
        } catch (Exception ignore) {
        }
        // try last JSON object in text
        int brace = cleaned.lastIndexOf('{');
        if (brace >= 0) {
            try {
                JSONObject root = JSON.parseObject(cleaned.substring(brace));
                if (root != null && StringUtils.isNotBlank(root.getString("report_markdown"))) {
                    return root.getString("report_markdown");
                }
            } catch (Exception ignore) {
            }
        }
        return rawOutput.trim();
    }

    public JSONArray extractTraceIndex(String rawOutput) {
        if (StringUtils.isBlank(rawOutput)) {
            return new JSONArray();
        }
        String cleaned = rawOutput
                .replaceAll("```json\\s*", "")
                .replaceAll("```", "")
                .trim();
        try {
            JSONObject root = JSON.parseObject(cleaned);
            if (root != null && root.getJSONArray("trace_index") != null) {
                return root.getJSONArray("trace_index");
            }
        } catch (Exception ignore) {
        }
        int brace = cleaned.lastIndexOf('{');
        if (brace >= 0) {
            try {
                JSONObject root = JSON.parseObject(cleaned.substring(brace));
                if (root != null && root.getJSONArray("trace_index") != null) {
                    return root.getJSONArray("trace_index");
                }
            } catch (Exception ignore) {
            }
        }
        return new JSONArray();
    }

    private void readStdout(Process process, StringBuilder stdout, StringBuilder assistantText,
                            ReportStreamFilter filter, Consumer<JSONObject> onEvent, int[] usageHolder) {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                stdout.append(line).append('\n');
                JSONObject event;
                try {
                    event = JSON.parseObject(line);
                } catch (Exception e) {
                    continue;
                }
                if (event == null) {
                    continue;
                }
                String type = event.getString("type");
                if ("tool_execution_start".equals(type) || "tool_execution_end".equals(type)) {
                    filter.onToolEvent(type);
                    if (onEvent != null) {
                        try {
                            onEvent.accept(buildToolSsePayload(event));
                        } catch (Exception e) {
                            log.warn("onEvent failed", e);
                        }
                    }
                    continue;
                }
                if ("message_update".equals(type)) {
                    JSONObject assistantMessageEvent = event.getJSONObject("assistantMessageEvent");
                    if (assistantMessageEvent != null
                            && "text_delta".equals(assistantMessageEvent.getString("type"))) {
                        String delta = assistantMessageEvent.getString("delta");
                        if (StringUtils.isNotBlank(delta)) {
                            assistantText.append(delta);
                            filter.onTextDelta(delta);
                        }
                    }
                } else if (("message_end".equals(type) || "turn_end".equals(type))) {
                    JSONObject message = event.getJSONObject("message");
                    if ("message_end".equals(type) && message != null) {
                        JSONObject usage = message.getJSONObject("usage");
                        if (usage != null) {
                            usageHolder[0] += usage.getIntValue("input");
                            usageHolder[1] += usage.getIntValue("output");
                        }
                    }
                    boolean hasToolCall = messageHasToolCall(message);
                    filter.onMessageEnd(hasToolCall);
                    if (assistantText.length() == 0) {
                        String text = extractAssistantMessageText(message);
                        if (StringUtils.isNotBlank(text)) {
                            assistantText.append(text);
                            if (!hasToolCall) {
                                filter.onTextDelta(text);
                                filter.onMessageEnd(false);
                            }
                        }
                    }
                } else if ("agent_end".equals(type)) {
                    filter.onAgentEnd();
                }
            }
        } catch (Exception e) {
            log.warn("read pi stdout failed", e);
        }
    }

    private static boolean messageHasToolCall(JSONObject message) {
        if (message == null) {
            return false;
        }
        JSONArray content = message.getJSONArray("content");
        if (content == null) {
            return false;
        }
        for (int i = 0; i < content.size(); i++) {
            JSONObject part = content.getJSONObject(i);
            if (part != null && "toolCall".equals(part.getString("type"))) {
                return true;
            }
        }
        return false;
    }

    /** 压缩工具事件，供前端步骤流使用（避免把大段 tool result 推给浏览器） */
    private static JSONObject buildToolSsePayload(JSONObject event) {
        JSONObject out = new JSONObject();
        String type = event.getString("type");
        out.put("phase", "tool_execution_start".equals(type) ? "start" : "end");
        out.put("toolCallId", event.getString("toolCallId"));
        out.put("toolName", event.getString("toolName"));
        JSONObject args = event.getJSONObject("args");
        if (args != null) {
            out.put("args", args);
        }
        if ("tool_execution_end".equals(type)) {
            Boolean isError = event.getBoolean("isError");
            out.put("isError", isError != null && isError);
            out.put("summary", summarizeToolResult(event.getString("toolName"), event.getJSONObject("result"), args));
        } else {
            out.put("summary", summarizeToolStart(event.getString("toolName"), args));
        }
        return out;
    }

    private static String summarizeToolStart(String toolName, JSONObject args) {
        String name = toolName == null ? "tool" : toolName;
        if ("datasheet_ls".equals(name)) {
            return "列出 datasheet 文件";
        }
        if ("datasheet_grep".equals(name)) {
            String q = args != null ? args.getString("query") : null;
            return StringUtils.isNotBlank(q) ? "搜索：" + truncate(q, 60) : "搜索 datasheet";
        }
        if ("datasheet_read".equals(name)) {
            String p = args != null ? args.getString("path") : null;
            String base = p != null ? Path.of(p).getFileName().toString() : "datasheet";
            return "读取 " + base;
        }
        return "调用 " + name;
    }

    private static String summarizeToolResult(String toolName, JSONObject result, JSONObject args) {
        String start = summarizeToolStart(toolName, args);
        if (result == null) {
            return start;
        }
        try {
            JSONObject details = result.getJSONObject("details");
            if (details == null) {
                return start;
            }
            if ("datasheet_ls".equals(toolName)) {
                JSONArray entries = details.getJSONArray("entries");
                int n = entries == null ? 0 : entries.size();
                return "列出 " + n + " 个 datasheet 文件";
            }
            if ("datasheet_grep".equals(toolName)) {
                JSONArray matches = details.getJSONArray("matches");
                int n = matches == null ? 0 : matches.size();
                String q = details.getString("query");
                if (StringUtils.isBlank(q) && args != null) {
                    q = args.getString("query");
                }
                return "搜索 " + (StringUtils.isBlank(q) ? "" : ("「" + truncate(q, 40) + "」")) + " → " + n + " 处";
            }
            if ("datasheet_read".equals(toolName)) {
                Integer len = details.getInteger("length");
                String path = details.getString("path");
                String base = path != null ? Path.of(path).getFileName().toString() : "datasheet";
                return "读取 " + base + (len != null ? ("（" + len + " 字）") : "");
            }
        } catch (Exception ignore) {
        }
        return start;
    }

    private void readStderr(Process process, StringBuilder stderr) {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(process.getErrorStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                stderr.append(line).append('\n');
            }
        } catch (Exception e) {
            log.warn("read pi stderr failed", e);
        }
    }

    private String extractAssistantMessageText(JSONObject message) {
        if (message == null) {
            return "";
        }
        JSONArray content = message.getJSONArray("content");
        if (content == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < content.size(); i++) {
            JSONObject part = content.getJSONObject(i);
            if (part != null && "text".equals(part.getString("type"))) {
                sb.append(part.getString("text"));
            }
        }
        return sb.toString();
    }

    private static String truncate(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() <= max ? s : s.substring(0, max) + "...";
    }

    /** Strip pi @file expansion echo that models sometimes repeat. */
    static String stripFileEcho(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        return text.replaceAll("(?s)<file\\s+name=\"[^\"]+\">.*?</file>\\s*", "").trim();
    }

    /**
     * 过滤工具回合旁白，只把最终报告正文推给前端：
     * - 工具调用前/之间的 "Let me read..." 等不推送
     * - 至少完成过一次工具后，若正文出现 Markdown 标题则开始流式推送报告
     * - 同时剥离开头 &lt;file&gt; 回显
     * - 可选 tailMarker：检出后停止推送，标记之后的内容累积为机器可读尾段（trace_index）
     */
    private static final class ReportStreamFilter {
        private final Consumer<String> delegate;
        private final String tailMarker;
        private final StringBuilder turnBuf = new StringBuilder();
        private final StringBuilder fileSkipBuf = new StringBuilder();
        private final StringBuilder holdBuf = new StringBuilder();
        private final StringBuilder traceBuf = new StringBuilder();
        private boolean traceMode = false;
        private int pendingTools = 0;
        private boolean toolsEverRan = false;
        private boolean reportLive = false;
        private boolean fileEchoDecided = false;
        private boolean skippingFileEcho = false;

        ReportStreamFilter(Consumer<String> delegate, String tailMarker) {
            this.delegate = delegate;
            this.tailMarker = StringUtils.isBlank(tailMarker) ? null : tailMarker;
        }

        String getTraceJson() {
            if (!traceMode) {
                return null;
            }
            String s = traceBuf.toString().trim();
            return s.isEmpty() ? null : s;
        }

        /** 所有对外输出统一走这里：tailMarker 模式下保留末尾一小段以识别跨 delta 的标记 */
        private void emit(String text) {
            if (delegate == null || text == null || text.isEmpty()) {
                return;
            }
            if (tailMarker == null) {
                delegate.accept(text);
                return;
            }
            if (traceMode) {
                traceBuf.append(text);
                return;
            }
            holdBuf.append(text);
            // 取最后一次出现，防止报告正文恰好引用该字符串
            int idx = holdBuf.lastIndexOf(tailMarker);
            if (idx >= 0) {
                String before = holdBuf.substring(0, idx);
                if (!before.isEmpty()) {
                    delegate.accept(before);
                }
                traceMode = true;
                traceBuf.append(holdBuf.substring(idx + tailMarker.length()));
                holdBuf.setLength(0);
                return;
            }
            int keep = tailMarker.length();
            if (holdBuf.length() > keep) {
                String out = holdBuf.substring(0, holdBuf.length() - keep);
                delegate.accept(out);
                holdBuf.delete(0, holdBuf.length() - keep);
            }
        }

        void onToolEvent(String type) {
            if ("tool_execution_start".equals(type)) {
                pendingTools++;
                toolsEverRan = true;
                // 新工具开始：若尚未进入报告流，丢掉旁白；已像报告的缓冲保留
                if (!reportLive && !shouldStartReport(turnBuf)) {
                    turnBuf.setLength(0);
                }
            } else if ("tool_execution_end".equals(type)) {
                pendingTools = Math.max(0, pendingTools - 1);
                // 工具刚结束且缓冲已像报告：立刻开流，避免再等下一轮模型思考
                if (!reportLive && pendingTools == 0 && shouldStartReport(turnBuf)) {
                    reportLive = true;
                    String report = trimToReportStart(turnBuf.toString());
                    turnBuf.setLength(0);
                    if (!report.isEmpty()) {
                        emit(report);
                    }
                }
            }
        }

        void onTextDelta(String delta) {
            if (delegate == null || delta == null || delta.isEmpty()) {
                return;
            }
            // 工具执行中的文本极少见，一律当旁白
            if (pendingTools > 0) {
                return;
            }
            String cleaned = stripLeadingFileEcho(delta);
            if (cleaned == null || cleaned.isEmpty()) {
                return;
            }
            if (reportLive) {
                emit(cleaned);
                return;
            }
            turnBuf.append(cleaned);
            if (shouldStartReport(turnBuf) || (toolsEverRan && turnBuf.length() >= 80)) {
                reportLive = true;
                String report = shouldStartReport(turnBuf)
                        ? trimToReportStart(turnBuf.toString())
                        : turnBuf.toString();
                turnBuf.setLength(0);
                if (!report.isEmpty()) {
                    emit(report);
                }
            }
        }

        void onMessageEnd(boolean hasToolCall) {
            if (hasToolCall) {
                // 带 toolCall 的消息：正文是旁白（保留已像报告的缓冲）
                if (!shouldStartReport(turnBuf)) {
                    turnBuf.setLength(0);
                }
                return;
            }
            if (reportLive) {
                return;
            }
            // 无工具场景或工具后终稿：阈值放宽，尽早开流
            if (!toolsEverRan || turnBuf.length() > 60) {
                if (turnBuf.length() > 0 && delegate != null) {
                    reportLive = true;
                    emit(shouldStartReport(turnBuf) ? trimToReportStart(turnBuf.toString()) : turnBuf.toString());
                    turnBuf.setLength(0);
                }
            } else {
                turnBuf.setLength(0);
            }
        }

        void onAgentEnd() {
            if (!reportLive && turnBuf.length() > 0 && delegate != null) {
                reportLive = true;
                emit(turnBuf.toString());
                turnBuf.setLength(0);
            }
        }

        void flush() {
            onAgentEnd();
            if (fileSkipBuf.length() > 0 && !skippingFileEcho && delegate != null && reportLive) {
                emit(fileSkipBuf.toString());
                fileSkipBuf.setLength(0);
            }
            // 未检出标记时 hold 残余是正文尾巴，补发
            if (tailMarker != null && !traceMode && holdBuf.length() > 0 && delegate != null) {
                delegate.accept(holdBuf.toString());
                holdBuf.setLength(0);
            }
        }

        private static boolean shouldStartReport(StringBuilder buf) {
            if (buf == null || buf.length() == 0) {
                return false;
            }
            String s = buf.toString().stripLeading();
            if (s.isEmpty()) {
                return false;
            }
            if (s.startsWith("#") || s.startsWith("**重要") || s.startsWith("**结论")) {
                return true;
            }
            if (s.contains("\n# ") || s.contains("\n## ") || s.contains("\n### ")) {
                return true;
            }
            // 中文常见报告开头
            return s.startsWith("一、") || s.startsWith("1.") || s.startsWith("1、")
                    || s.contains("Pin2Pin") || s.contains("替代分析") || s.contains("对比结论");
        }

        /** 丢掉 Markdown 标题之前的工具旁白（如 Let me compile...） */
        private static String trimToReportStart(String s) {
            if (s == null || s.isEmpty()) {
                return "";
            }
            String t = s.stripLeading();
            if (t.startsWith("#") || t.startsWith("**重要结论")) {
                return t;
            }
            int h1 = indexOfLineStart(t, "# ");
            int h2 = indexOfLineStart(t, "## ");
            int hr = indexOfLineStart(t, "---");
            int pick = -1;
            for (int i : new int[]{h1, h2, hr}) {
                if (i >= 0 && (pick < 0 || i < pick)) {
                    pick = i;
                }
            }
            if (pick >= 0) {
                return t.substring(pick).stripLeading();
            }
            return t;
        }

        private static int indexOfLineStart(String s, String marker) {
            if (s.startsWith(marker)) {
                return 0;
            }
            String needle = "\n" + marker;
            int i = s.indexOf(needle);
            return i < 0 ? -1 : i + 1;
        }

        private String stripLeadingFileEcho(String delta) {
            if (fileEchoDecided && !skippingFileEcho) {
                return delta;
            }
            fileSkipBuf.append(delta);
            if (!fileEchoDecided) {
                String s = fileSkipBuf.toString().stripLeading();
                if (s.startsWith("<file")) {
                    skippingFileEcho = true;
                    fileEchoDecided = true;
                } else if (s.length() >= 8 || (s.length() > 0 && !"<file".startsWith(s) && !s.startsWith("<"))) {
                    fileEchoDecided = true;
                    skippingFileEcho = false;
                    String out = fileSkipBuf.toString();
                    fileSkipBuf.setLength(0);
                    return out;
                } else {
                    return null;
                }
            }
            if (skippingFileEcho) {
                String s = fileSkipBuf.toString();
                int end = s.indexOf("</file>");
                if (end >= 0) {
                    String rest = s.substring(end + "</file>".length()).replaceFirst("^\\s*", "");
                    fileSkipBuf.setLength(0);
                    skippingFileEcho = false;
                    return rest.isEmpty() ? null : rest;
                }
                return null;
            }
            return delta;
        }
    }
}
