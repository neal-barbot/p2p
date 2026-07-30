package com.babata.chip.service;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.babata.chip.common.UserContext;
import com.babata.chip.common.dto.PdfParsedContentDTO;
import com.babata.chip.common.enums.AuthorityEnum;
import com.babata.chip.common.enums.ChipCompareStatusEnum;
import com.babata.chip.common.enums.StatusEnum;
import com.babata.chip.common.request.ChipAnalyzeRequest;
import com.babata.chip.common.response.LlmStreamResponse;
import com.babata.chip.common.response.deepseek.DeepSeekResponse;
import com.babata.chip.repository.ChipCompareRecordRepository;
import com.babata.chip.repository.ChipCompareTraceRepository;
import com.babata.chip.repository.MessageRepository;
import com.babata.chip.repository.SessionRepository;
import com.babata.chip.service.Pin2PinWorkspaceService;
import com.babata.chip.repository.entity.ChipCompareRecordDO;
import com.babata.chip.repository.entity.ChipCompareTraceDO;
import com.babata.chip.repository.entity.SessionDO;
import com.babata.chip.repository.entity.UserBalanceDO;
import com.babata.chip.util.FileMd5Util;
import jakarta.annotation.Resource;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;

/**
 * 芯片对比唯一入口（流式/非流式共用核心方法）：
 * 缓存命中克隆 → 为 Source 生成 PyMuPDF4LLM Parse Revision（失败降级无溯源文本）→ pi（contextFiles + 尾部 TRACE-INDEX）
 * → DeepSeek 官方 API 回退 → 同步落 record + trace 校验 → 扣费。
 */
@Service
public class ChipComparePipelineService {
    private static final Logger log = LoggerFactory.getLogger(ChipComparePipelineService.class);

    /** 共享 HttpClient：每次请求新建会各带一套连接池 + selector 线程 */
    private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(20))
            .build();

    private static final String DEFAULT_MODEL = "deepseek-v4-flash";
    /** pi 输出尾部的机器可读段标记：之后只允许 trace_index JSON 数组 */
    private static final String TRACE_TAIL_MARKER = "---TRACE-INDEX---";
    /** 按需查阅模式的上下文文件单芯片最大字符数。 */
    private static final int PI_CONTEXT_FILE_MAX_CHARS = 200_000;
    /** DeepSeek 回退时 prompt 内联 datasheet 单芯片最大字符数 */
    private static final int DS_INLINE_MAX_CHARS_PER_CHIP = 50_000;
    private static final String DEFAULT_SYSTEM_PROMPT = "You are an expert chip analysis engineer";
    private static final float DEFAULT_TEMPERATURE = 0.3f;
    private static final int DEFAULT_MAX_TOKENS = 8192;

    @Resource
    private ChipCompareRecordRepository chipCompareRecordRepository;

    @Resource
    private ChipCompareTraceRepository chipCompareTraceRepository;

    @Resource
    private PdfParseCacheService pdfParseCacheService;

    @Resource
    private PdfTextCacheService pdfTextCacheService;

    /** 多文件解析并行用：与上传预热共用同一个「阻塞等外部 IO」型线程池 */
    @Resource(name = "pdfWarmupExecutor")
    private Executor pdfWarmupExecutor;

    @Resource
    private UserBalanceService userBalanceService;

    @Resource
    private ChipCompareTraceVerifyService chipCompareTraceVerifyService;

    @Resource
    private PiAgentService piAgentService;

    @Resource
    private SessionRepository sessionRepository;

    @Resource
    private MessageRepository messageRepository;

    @Value("${chip.pin2pin.consume-amount}")
    private BigDecimal consumeAmount;

    @Value("${chip.compare.max-chip-count:10}")
    private Integer maxChipCount;

    @Value("${chip.compare.min-chip-count:2}")
    private Integer minChipCount;

    @Value("${chip.compare.pi.enabled:true}")
    private boolean piEnabled;

    @Value("${chip.compare.pi.extension-path:/home/chip/.pi/extensions/chip-compare.ts}")
    private String piCompareExtensionPath;

    @Value("${chip.compare.pi.tools-extension-path:/home/chip/.pi/extensions/chip-datasheet-tools.ts}")
    private String piToolsExtensionPath;

    /** 1M context 模型优先全文直注入，避免 agent 对同一 datasheet 反复 read。 */
    @Value("${chip.compare.pi.inline-context-enabled:true}")
    private boolean piInlineContextEnabled;

    /** 全部 datasheet 合计字符上限；保留模型指令、输出和 trace 所需上下文余量。 */
    @Value("${chip.compare.pi.inline-context-max-chars:850000}")
    private int piInlineContextMaxChars;

    @Value("${deepseek.api-key:}")
    private String deepSeekApiKey;

    @Value("${deepseek.base-url:https://api.deepseek.com/chat/completions}")
    private String deepSeekApiUrl;

    public PipelineResult analyzeWithStream(SseEmitter emitter, ChipAnalyzeRequest request, UserContext userContext) throws Exception {
        return analyze(request, userContext, emitter, true);
    }

    public PipelineResult analyzeWithoutStream(ChipAnalyzeRequest request, UserContext userContext, boolean consumeBalance) throws Exception {
        return analyze(request, userContext, null, consumeBalance);
    }

    private PipelineResult analyze(ChipAnalyzeRequest request, UserContext userContext, SseEmitter emitter, boolean consumeBalance) throws Exception {
        // 前置校验失败直接抛：流式由控制器兜底发 error 事件，非流式由调用方转错误响应
        long t0 = System.currentTimeMillis();
        fillDefaults(request);
        validateRequest(request);
        // 尽早推送准备态 tool，避免用户在 pi 冷启动/首轮 LLM 前长时间无反馈
        sendToolProgress(emitter, "datasheet_prepare", "start", "校验请求并准备 datasheet 上下文");

        Integer userId = userContext.getUserid();
        boolean unlimited = isSuper(userContext);
        if (consumeBalance && !unlimited) {
            checkBalance(userId);
        }

        // 缓存 key 含文件内容 MD5：同料号不同 PDF 版本不会错误命中
        List<String> fileMd5List = new ArrayList<>();
        for (String fileName : request.getFileList()) {
            fileMd5List.add(pdfParseCacheService.getFileMd5(fileName));
        }
        boolean cacheable = StringUtils.isBlank(request.getUserPrompt());
        String cacheKey = cacheable
                ? buildCacheKey(request.getChipPartNumberList(), fileMd5List, request.getModelName(), request.getLanguage())
                : null;
        if (cacheKey != null) {
            ChipCompareRecordDO cached = chipCompareRecordRepository.getLatestSuccessRecordByCacheKey(cacheKey);
            if (cached != null && StringUtils.isNotBlank(cached.getResult())) {
                sendToolProgress(emitter, "datasheet_prepare", "end", "命中缓存，直接返回报告");
                return handleCacheHit(cached, request, userContext, emitter);
            }
        }

        long t1 = System.currentTimeMillis();
        log.info("analyze prep_ms={}", (t1 - t0));

        // Parse Revision 层：优先 PyMuPDF4LLM，失败时降级为 PDFBox 无溯源文本
        List<PdfParsedContentDTO> parsedContents;
        try {
            parsedContents = parseAll(request);
        } catch (Exception e) {
            log.error("analyze parse pdf failed, userId={}", userId, e);
            writeFailedRecord(userId, request, ChipCompareStatusEnum.PDF_PROCESS_ERROR.getCode(), "", 0);
            if (emitter == null) {
                throw e;
            }
            sendStream(emitter, "error", "PDF 解析失败: " + e.getMessage(), true);
            return null;
        }
        long t2 = System.currentTimeMillis();
        log.info("analyze parsed, pdf_ms={}", (t2 - t1));

        // 会话：v2 Workspace 传入 sessionId 时复用；否则新建（旧版 /chip/compare 行为）
        Long sessionId = resolveOrCreateSession(userId, request);
        Map<String, String> fullContextFiles = buildFullContextFiles(request.getChipPartNumberList(), parsedContents);
        boolean inlineContext = shouldInlineContext(fullContextFiles);
        Map<String, String> contextFiles = inlineContext
                ? fullContextFiles : buildContextFiles(request.getChipPartNumberList(), parsedContents);
        String piPrompt = buildComparePrompt(request, parsedContents, inlineContext ? contextFiles : null);
        // 全文直读 prompt 可达数十万字符；会话记录只保留任务摘要，避免把 datasheet 再复制进数据库。
        String sessionPrompt = inlineContext
                ? buildComparePrompt(request, parsedContents, null) + "\n[全文上下文已直接注入 Pi，本记录不重复存储全文]"
                : piPrompt;
        messageRepository.addMessage(sessionId, Long.valueOf(userId), "user", sessionPrompt,
                request.getModelName(), StatusEnum.VALID.getCode());
        sendStream(emitter, "session", String.valueOf(sessionId), false);
        // AI UI 协议：正文、工具状态和最终报告模型各走独立事件，前端不再从一段 Markdown 猜 UI。
        sendStream(emitter, "report_start", "", false);

        StringBuilder totalResult = new StringBuilder();
        final int[] tokenHolder = {0, 0};
        boolean usedPi = false;
        String traceJson = null;
        String deepSeekPrompt = null;

        if (piEnabled && piAgentService.isAvailableCached()) {
            final boolean[] streamedAny = {false};
            try {
                sendToolProgress(emitter, "datasheet_prepare", "end",
                        inlineContext
                                ? "全文上下文已注入（" + contextFiles.size() + " 个 datasheet），直接对比"
                                : "上下文已就绪（" + contextFiles.size() + " 个 datasheet），开始按需查阅");
                StringBuilder buffer = new StringBuilder();
                final long[] lastFlushMs = {0L};
                PiAgentService.PiRunResult piResult = piAgentService.runStreamingWithResult(
                        inlineContext ? List.of(piCompareExtensionPath) : List.of(piToolsExtensionPath, piCompareExtensionPath),
                        piPrompt, request.getModelName(),
                        delta -> {
                            try {
                                streamedAny[0] = true;
                                buffer.append(delta);
                                // 时间窗口节流，不阻塞 pi-stdout 读取线程
                                long now = System.currentTimeMillis();
                                if ((buffer.length() > 0 && now - lastFlushMs[0] >= 50) || buffer.length() > 40) {
                                    sendStream(emitter, "text_delta", buffer.toString(), false);
                                    buffer.setLength(0);
                                    lastFlushMs[0] = now;
                                }
                            } catch (Exception e) {
                                throw new RuntimeException(e);
                            }
                        },
                        inlineContext ? null : contextFiles,
                        toolEvent -> {
                            try {
                                sendStream(emitter, "tool", toolEvent.toJSONString(), false);
                            } catch (Exception e) {
                                throw new RuntimeException(e);
                            }
                        },
                        TRACE_TAIL_MARKER);
                if (buffer.length() > 0) {
                    sendStream(emitter, "text_delta", buffer.toString(), false);
                }
                totalResult.append(piResult.getReport());
                traceJson = piResult.getTraceJson();
                tokenHolder[0] = piResult.getInputTokens();
                tokenHolder[1] = piResult.getOutputTokens();
                usedPi = true;
                log.info("analyze pi success, chars={}", totalResult.length());
            } catch (IllegalArgumentException modelEx) {
                // 模型白名单拒绝等输入错误：直接报错，不回退、不计熔断
                log.warn("analyze pi rejected: {}", modelEx.getMessage());
                writeFailedRecord(userId, request, ChipCompareStatusEnum.FAILED.getCode(), piPrompt, elapsed(t2));
                if (emitter == null) {
                    throw modelEx;
                }
                sendStream(emitter, "error", modelEx.getMessage(), true);
                return null;
            } catch (Exception piEx) {
                log.warn("analyze pi failed: {}", piEx.getMessage());
                if (streamedAny[0]) {
                    // 已向用户推送部分内容，无法干净回退
                    writeFailedRecord(userId, request, ChipCompareStatusEnum.FAILED.getCode(), piPrompt, elapsed(t2));
                    if (emitter == null) {
                        throw piEx;
                    }
                    sendStream(emitter, "error", "报告生成中断，请重新生成（" + piEx.getMessage() + "）", true);
                    return null;
                }
                totalResult.setLength(0);
            }
        }

        if (!usedPi) {
            if (StringUtils.isBlank(deepSeekApiKey)) {
                log.error("analyze fallback unavailable: deepseek.api-key is not configured");
                writeFailedRecord(userId, request, ChipCompareStatusEnum.FAILED.getCode(), "", elapsed(t2));
                if (emitter == null) {
                    throw new IllegalStateException("模型服务未配置密钥");
                }
                sendStream(emitter, "error", "模型服务未配置密钥，请联系管理员", true);
                return null;
            }
            try {
                deepSeekPrompt = buildDeepSeekPrompt(request, parsedContents);
                streamViaDeepSeek(emitter, request, deepSeekPrompt, totalResult, tokenHolder);
            } catch (Exception e) {
                log.error("analyze deepseek stream error", e);
                writeFailedRecord(userId, request, ChipCompareStatusEnum.FAILED.getCode(), deepSeekPrompt, elapsed(t2));
                if (emitter == null) {
                    throw e;
                }
                sendStream(emitter, "error", e.getMessage(), true);
                return null;
            }
        }

        long t3 = System.currentTimeMillis();
        log.info("analyze finished, via={} pdf_ms={} llm_ms={} total_ms={}",
                usedPi ? "pi" : "deepseek", (t2 - t1), (t3 - t2), (t3 - t1));

        // 同步落 record（selectKey 回填 id，trace 依赖它）
        ChipCompareRecordDO record = new ChipCompareRecordDO();
        record.setUserId(userId);
        record.setFirstChipPartNumber(request.getChipPartNumberList().get(0));
        record.setSecondChipPartNumber(request.getChipPartNumberList().size() > 1
                ? request.getChipPartNumberList().get(1) : request.getChipPartNumberList().get(0));
        record.setFileList(request.getFileList().toString());
        record.setStatus(ChipCompareStatusEnum.SUCCESS.getCode());
        record.setPrompt(usedPi ? piPrompt : deepSeekPrompt);
        record.setApiSupplier(usedPi ? "pi" : "deepseek");
        record.setModel(request.getModelName());
        record.setInputTokens(tokenHolder[0]);
        record.setOutputTokens(tokenHolder[1]);
        boolean charged = consumeBalance && !unlimited;
        record.setCost(charged ? consumeAmount : BigDecimal.ZERO);
        record.setDuration(elapsed(t2));
        record.setResult(totalResult.toString());
        record.setCacheKey(cacheKey != null ? cacheKey : "");
        record.setChipPartNumbers(JSON.toJSONString(request.getChipPartNumberList()));
        record.setLanguage(request.getLanguage());
        record.setCreateTime(Date.from(Instant.now()));
        record.setModifyTime(Date.from(Instant.now()));
        chipCompareRecordRepository.addRecord(record);
        Integer recordId = record.getId();
        if (recordId == null) {
            log.warn("analyze record id not backfilled, skip trace persistence");
        }

        // 溯源：仅 pi 路径产出（DeepSeek 回退无 trace，属可接受降级）
        if (usedPi && StringUtils.isNotBlank(traceJson) && recordId != null) {
            try {
                JSONArray traceIndex = parseTraceIndex(traceJson);
                if (!traceIndex.isEmpty()) {
                    chipCompareTraceRepository.replaceByRecordId(recordId,
                            buildTraces(recordId, traceIndex, request.getChipPartNumberList(), parsedContents));
                }
            } catch (Exception e) {
                log.warn("analyze trace parse/verify failed, recordId={}: {}", recordId, e.getMessage());
            }
        }

        Long assistantMessageId = messageRepository.addMessage(sessionId, Long.valueOf(userId), "assistant",
                totalResult.toString(), request.getModelName(), StatusEnum.VALID.getCode());
        if (charged) {
            userBalanceService.consumeBalance(userId, null, consumeAmount);
        }
        sendReportModel(emitter, totalResult.toString());
        sendStream(emitter, "done",
                "{\"messageId\":" + assistantMessageId + ",\"recordId\":" + recordId + "}", true);
        return new PipelineResult(recordId, false, totalResult.toString());
    }

    /**
     * 缓存命中：克隆 record + trace 给当前用户（归属校验/export/traces 均依赖 record.userId），
     * 不扣费；同时建 session 保证 QA 追问可用。
     */
    private PipelineResult handleCacheHit(ChipCompareRecordDO cached, ChipAnalyzeRequest request,
                                          UserContext userContext, SseEmitter emitter) throws Exception {
        Integer userId = userContext.getUserid();
        ChipCompareRecordDO clone = new ChipCompareRecordDO();
        clone.setUserId(userId);
        clone.setFirstChipPartNumber(cached.getFirstChipPartNumber());
        clone.setSecondChipPartNumber(cached.getSecondChipPartNumber());
        clone.setFileList(cached.getFileList());
        clone.setStatus(ChipCompareStatusEnum.SUCCESS.getCode());
        clone.setPrompt(cached.getPrompt());
        clone.setApiSupplier(StringUtils.defaultString(cached.getApiSupplier()) + "|cache");
        clone.setModel(cached.getModel());
        clone.setInputTokens(cached.getInputTokens());
        clone.setOutputTokens(cached.getOutputTokens());
        clone.setCost(BigDecimal.ZERO);
        clone.setDuration(0);
        clone.setResult(cached.getResult());
        clone.setCacheKey(cached.getCacheKey());
        clone.setChipPartNumbers(cached.getChipPartNumbers());
        clone.setLanguage(StringUtils.defaultIfBlank(cached.getLanguage(), "zh"));
        clone.setCreateTime(Date.from(Instant.now()));
        clone.setModifyTime(Date.from(Instant.now()));
        chipCompareRecordRepository.addRecord(clone);
        Integer recordId = clone.getId();

        if (recordId != null) {
            List<ChipCompareTraceDO> traces = chipCompareTraceRepository.listByRecordId(cached.getId());
            if (!traces.isEmpty()) {
                for (ChipCompareTraceDO trace : traces) {
                    trace.setId(null);
                    trace.setRecordId(null);
                }
                chipCompareTraceRepository.replaceByRecordId(recordId, traces);
            }
        }

        Long sessionId = resolveOrCreateSession(userContext.getUserid(), request);
        messageRepository.addMessage(sessionId, Long.valueOf(userContext.getUserid()), "user", buildComparePrompt(request, null, null),
                request.getModelName(), StatusEnum.VALID.getCode());
        sendStream(emitter, "session", String.valueOf(sessionId), false);
        Long assistantMessageId = messageRepository.addMessage(sessionId, Long.valueOf(userContext.getUserid()), "assistant",
                cached.getResult(), request.getModelName(), StatusEnum.VALID.getCode());
        sendStream(emitter, "report_start", "", false);
        sendStream(emitter, "text_delta", cached.getResult(), false);
        sendReportModel(emitter, cached.getResult());
        sendStream(emitter, "done",
                "{\"messageId\":" + assistantMessageId + ",\"recordId\":" + recordId + ",\"cacheHit\":true}", true);
        log.info("analyze cache hit, cloned record {} -> {} for userId={}", cached.getId(), recordId, userId);
        return new PipelineResult(recordId, true, cached.getResult());
    }

    /**
     * 并行为各 Source 生成 Parse Revision；失败降级 PdfTextCacheService 无溯源文本（溯源校验自动跳过）。
     * 串行时冷缓存下的耗时是「各文件解析时间之和」，并行后是「最慢的那份」——
     * 2 份 datasheet 的 compare 首次请求可直接省掉约一半等待。
     * 顺序必须与 fileList 一致：contextFiles / 溯源都按下标对应芯片。
     */
    private List<PdfParsedContentDTO> parseAll(ChipAnalyzeRequest request) throws Exception {
        int size = request.getFileList().size();
        if (size == 1) {
            return List.of(parseOne(
                    request.getFileList().get(0),
                    request.getChipPartNumberList().get(0),
                    revisionAt(request, 0)
            ));
        }
        List<CompletableFuture<PdfParsedContentDTO>> futures = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            String fileName = request.getFileList().get(i);
            String chipPartNumber = request.getChipPartNumberList().get(i);
            String parseRevisionId = revisionAt(request, i);
            futures.add(CompletableFuture.supplyAsync(() -> {
                try {
                    return parseOne(fileName, chipPartNumber, parseRevisionId);
                } catch (Exception e) {
                    throw new CompletionException(e);
                }
            }, pdfWarmupExecutor));
        }
        List<PdfParsedContentDTO> parsedContents = new ArrayList<>(size);
        try {
            for (CompletableFuture<PdfParsedContentDTO> future : futures) {
                parsedContents.add(future.join());
            }
        } catch (CompletionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof Exception ex) {
                throw ex;
            }
            throw e;
        }
        return parsedContents;
    }

    /** 单文件解析 + 纯文本降级（与原串行逻辑等价） */
    private PdfParsedContentDTO parseOne(String fileName, String chipPartNumber) throws Exception {
        return parseOne(fileName, chipPartNumber, null);
    }

    private PdfParsedContentDTO parseOne(
            String fileName,
            String chipPartNumber,
            String parseRevisionId
    ) throws Exception {
        if (PdfParseRevisionValidator.isSupportedRevisionId(parseRevisionId)) {
            PdfParsedContentDTO revision = pdfParseCacheService.getReadyRevision(fileName);
            if (revision == null) {
                throw new IllegalStateException("selected_parse_revision_unavailable");
            }
            return revision;
        }
        if (StringUtils.startsWith(parseRevisionId, "pdfbox:")) {
            return pdfBoxRevision(fileName);
        }
        try {
            return pdfParseCacheService.getOrParse(fileName, chipPartNumber);
        } catch (Exception parserError) {
            log.warn("Structured Parse Revision failed, fallback to PDFBox text, sourceName={}: {}",
                    fileName, parserError.getMessage());
            return pdfBoxRevision(fileName);
        }
    }

    private PdfParsedContentDTO pdfBoxRevision(String fileName) throws Exception {
        String text = pdfTextCacheService.getOrParse(fileName);
        PdfParsedContentDTO dto = new PdfParsedContentDTO();
        dto.setMarkdownWithAnchors(text);
        dto.setContentListJson(null);
        return dto;
    }

    private String revisionAt(ChipAnalyzeRequest request, int index) {
        List<String> revisions = request.getParseRevisionIdList();
        return revisions != null && index < revisions.size() ? revisions.get(index) : null;
    }

    private Map<String, String> buildContextFiles(List<String> chipPartNumbers, List<PdfParsedContentDTO> parsedContents) {
        return buildContextFiles(chipPartNumbers, parsedContents, PI_CONTEXT_FILE_MAX_CHARS);
    }

    /** 1M context 直读模式使用完整提取文本，不应用按需查阅模式的 20 万字符截断。 */
    private Map<String, String> buildFullContextFiles(List<String> chipPartNumbers, List<PdfParsedContentDTO> parsedContents) {
        return buildContextFiles(chipPartNumbers, parsedContents, Integer.MAX_VALUE);
    }

    private Map<String, String> buildContextFiles(List<String> chipPartNumbers,
                                                   List<PdfParsedContentDTO> parsedContents,
                                                   int maxCharsPerChip) {
        Map<String, String> contextFiles = new LinkedHashMap<>();
        for (int i = 0; i < parsedContents.size(); i++) {
            String chipName = i < chipPartNumbers.size() ? chipPartNumbers.get(i) : ("chip-" + (i + 1));
            String text = StringUtils.defaultString(parsedContents.get(i).getMarkdownWithAnchors());
            if (text.length() > maxCharsPerChip) {
                text = text.substring(0, maxCharsPerChip) + "\n...[TRUNCATED]";
            }
            contextFiles.put("芯片" + (i + 1) + "：" + chipName, text);
        }
        return contextFiles;
    }

    /**
     * pi 瘦 prompt：任务 + 芯片清单 + TOC/摘录（减少盲目 read）+ 限工具轮次 + 溯源契约。
     */
    private String buildComparePrompt(ChipAnalyzeRequest request, List<PdfParsedContentDTO> parsedContents,
                                      Map<String, String> inlineContextFiles) {
        StringBuilder sb = new StringBuilder();
        sb.append("请对以下芯片做完整的 Pin2Pin 替代分析，输出结构化 Markdown 技术报告。\n\n");
        sb.append("Markdown 格式硬约束：强调只允许使用 **text**（两个星号紧贴文字）；"
                + "禁止 ** text**、**text **、** text **。表格每一行都必须以 | 开始，"
                + "不得把表格第一列拆到表格外。\n\n");
        sb.append("待对比芯片：\n");
        int index = 1;
        for (String chip : request.getChipPartNumberList()) {
            sb.append(index++).append(". ").append(chip).append("\n");
        }
        if (inlineContextFiles != null && !inlineContextFiles.isEmpty()) {
            sb.append("\n# 工作方式（全文直读模式，必须遵守）\n");
            sb.append("所有 datasheet 全文已经直接放入本次上下文。不要调用 datasheet_ls / datasheet_grep / datasheet_read，直接基于全文完成对比。\n");
            sb.append("立即用「#」开头输出 Markdown 报告正文；报告写完后输出溯源块；缺失项标 N/A，禁止编造。\n");
            sb.append("\n# Datasheet 全文（唯一事实来源）\n");
            for (Map.Entry<String, String> entry : inlineContextFiles.entrySet()) {
                sb.append("\n## ").append(entry.getKey()).append("\n");
                sb.append(StringUtils.defaultString(entry.getValue())).append("\n");
            }
        } else {
            sb.append("\n# 工作方式（必须遵守，追求速度）\n");
            sb.append("1. 跳过 datasheet_ls（路径已在上下文清单给出）。立刻 datasheet_grep（全芯片合计 ≤3 次）。\n");
            sb.append("2. 每颗芯片最多 datasheet_read 1 次（limit≤6000）；目录/摘录已够用则不要 read。\n");
            sb.append("3. 工具轮次结束后立即用「#」开头输出 Markdown 报告正文；不要写「我将…」旁白。\n");
            sb.append("4. 报告写完后再输出溯源块；缺失项标 N/A，禁止编造。\n");
            if (parsedContents != null && !parsedContents.isEmpty()) {
            sb.append("\n# Datasheet 目录与摘录（优先据此写报告，不足再工具查阅）\n");
            for (int i = 0; i < parsedContents.size(); i++) {
                String chipName = i < request.getChipPartNumberList().size()
                        ? request.getChipPartNumberList().get(i) : ("芯片" + (i + 1));
                String text = StringUtils.defaultString(parsedContents.get(i).getMarkdownWithAnchors());
                sb.append("\n## ").append(chipName).append("\n");
                sb.append(extractToc(text, 20));
                sb.append("\n### 开头摘录\n");
                sb.append(excerptHead(text, 1800)).append("\n");
            }
            }
            sb.append("\ndatasheet 全文在下方「上下文文件」路径中，按需 grep/read；不要再 ls。\n");
        }
        sb.append("不要输出工具调用旁白。\n\n");
        sb.append("# 溯源输出要求（必须遵守）\n");
        sb.append("报告正文输出完毕后，另起一行输出 ").append(TRACE_TAIL_MARKER)
                .append("，随后只输出一个 JSON 数组，格式：\n");
        sb.append("[{\"param\":\"VDD\",\"param_category\":\"electrical\",\"chips\":[{\"chip\":\"型号\",\"value\":\"3.3V\","
                + "\"page\":1,\"block_id\":12,\"raw_text\":\"原文片段\",\"confidence\":\"high\"}],\"diff_level\":\"significant\"}]\n");
        sb.append("page/block_id 必须取自原文中的 [Page X, Block Y] 锚点注释；raw_text 必须是原文片段；不得编造。\n");
        sb.append(TRACE_TAIL_MARKER).append(" 之后不允许出现任何其他内容。\n");
        if (StringUtils.isNotBlank(request.getUserPrompt()) && !request.getUserPrompt().contains("%s")) {
            sb.append("\n用户补充要求：\n").append(request.getUserPrompt()).append("\n");
        }
        String languageConstraint = getLanguageConstraint(request.getLanguage());
        if (StringUtils.isNotBlank(languageConstraint)) {
            sb.append("\n").append(languageConstraint);
        }
        return sb.toString();
    }

    private boolean shouldInlineContext(Map<String, String> contextFiles) {
        if (!piInlineContextEnabled || contextFiles == null || contextFiles.isEmpty()) {
            return false;
        }
        long totalChars = 0L;
        for (String text : contextFiles.values()) {
            totalChars += StringUtils.length(text);
            if (totalChars > Math.max(1, piInlineContextMaxChars)) {
                return false;
            }
        }
        return true;
    }

    /** 从 Markdown/锚点文本抽取简要目录，减少盲目翻页 */
    private static String extractToc(String text, int maxLines) {
        if (StringUtils.isBlank(text)) {
            return "（无目录）\n";
        }
        StringBuilder toc = new StringBuilder();
        int n = 0;
        for (String line : text.split("\n")) {
            String t = line.trim();
            if (t.startsWith("#") || t.matches("^<!--\\s*\\[Page\\s+\\d+.*")) {
                if (t.length() > 160) {
                    t = t.substring(0, 160) + "…";
                }
                toc.append("- ").append(t).append("\n");
                if (++n >= maxLines) {
                    toc.append("- …\n");
                    break;
                }
            }
        }
        return toc.length() == 0 ? "（未识别到标题/锚点）\n" : toc.toString();
    }

    private static String excerptHead(String text, int maxChars) {
        if (StringUtils.isBlank(text)) {
            return "（空）";
        }
        String t = text.trim();
        if (t.length() <= maxChars) {
            return t;
        }
        return t.substring(0, maxChars) + "\n…[摘录截断，完整内容见上下文文件]";
    }

    /** DeepSeek 回退：全文内联（每芯片截断），沿用大报告模板 */
    private String buildDeepSeekPrompt(ChipAnalyzeRequest request, List<PdfParsedContentDTO> parsedContents) {
        StringBuilder chipContent = new StringBuilder();
        for (int i = 0; i < parsedContents.size(); i++) {
            String chipName = i < request.getChipPartNumberList().size()
                    ? request.getChipPartNumberList().get(i) : ("芯片" + (i + 1));
            String text = StringUtils.defaultIfBlank(parsedContents.get(i).getMarkdownWithAnchors(), "无内容");
            chipContent.append("芯片").append(i + 1).append("：").append(chipName).append("\n");
            chipContent.append("====原文内容====\n");
            if (text.length() > DS_INLINE_MAX_CHARS_PER_CHIP) {
                chipContent.append(text, 0, DS_INLINE_MAX_CHARS_PER_CHIP).append("...");
            } else {
                chipContent.append(text);
            }
            chipContent.append("\n\n");
        }

        String userPrompt = request.getUserPrompt();
        String finalPrompt;
        if (StringUtils.isBlank(userPrompt)) {
            finalPrompt = String.format(DEFAULT_USER_PROMPT_TEMPLATE, chipContent);
        } else if (userPrompt.contains("%s")) {
            finalPrompt = String.format(userPrompt, chipContent);
        } else {
            finalPrompt = userPrompt + "\n\n以下是芯片的文本内容：\n\n" + chipContent;
        }
        String languageConstraint = getLanguageConstraint(request.getLanguage());
        if (StringUtils.isNotBlank(languageConstraint)) {
            finalPrompt += "\n\n" + languageConstraint;
        }
        return finalPrompt;
    }

    /** DeepSeek 官方 API 流式回退（仅官方端点；ARK/第三方中转已移除） */
    private void streamViaDeepSeek(SseEmitter emitter, ChipAnalyzeRequest request, String userPrompt,
                                   StringBuilder totalResult, int[] tokenHolder) throws Exception {
        JSONObject requestBody = new JSONObject();
        requestBody.put("model", request.getModelName());
        requestBody.put("temperature", request.getTemperature() != null ? request.getTemperature() : DEFAULT_TEMPERATURE);
        requestBody.put("max_tokens", request.getMaxTokens() != null ? request.getMaxTokens() : DEFAULT_MAX_TOKENS);
        requestBody.put("stream", true);
        // DeepSeek V4：默认思考模式会把内容写到 reasoning_content，前端只读 content，需关闭 thinking
        String modelName = request.getModelName();
        if (modelName != null && (modelName.startsWith("deepseek-v4") || "deepseek-chat".equals(modelName))) {
            JSONObject thinking = new JSONObject();
            thinking.put("type", "disabled");
            requestBody.put("thinking", thinking);
        }
        JSONArray messages = new JSONArray();
        JSONObject systemMsg = new JSONObject();
        systemMsg.put("role", "system");
        systemMsg.put("content", StringUtils.defaultIfBlank(request.getSystemPrompt(), DEFAULT_SYSTEM_PROMPT));
        messages.add(systemMsg);
        JSONObject userMsg = new JSONObject();
        userMsg.put("role", "user");
        userMsg.put("content", userPrompt);
        messages.add(userMsg);
        requestBody.put("messages", messages);

        HttpRequest httpRequest = HttpRequest.newBuilder()
                .uri(URI.create(deepSeekApiUrl))
                .header("Authorization", "Bearer " + deepSeekApiKey)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(requestBody.toJSONString()))
                .timeout(Duration.ofSeconds(180))
                .build();

        HttpResponse<InputStream> response = HTTP_CLIENT.send(httpRequest, HttpResponse.BodyHandlers.ofInputStream());
        if (response.statusCode() != HttpStatus.OK.value()) {
            String errorBody;
            try (InputStream body = response.body()) {
                errorBody = new String(body.readAllBytes(), StandardCharsets.UTF_8);
            }
            throw new IllegalStateException("LLM API 请求失败，HTTP " + response.statusCode() + ": " + errorBody);
        }

        StringBuilder buffer = new StringBuilder();
        long lastFlushMs = 0L;
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(response.body(), StandardCharsets.UTF_8))) {
            String line;
            StringBuilder pending = new StringBuilder();
            while ((line = reader.readLine()) != null) {
                if (line.isEmpty()) {
                    continue;
                }
                if (line.startsWith("data:")) {
                    line = line.substring(5).trim();
                }
                if ("[DONE]".equals(line)) {
                    break;
                }
                pending.append(line);
                DeepSeekResponse resp;
                try {
                    resp = JSON.parseObject(pending.toString(), DeepSeekResponse.class);
                    pending.setLength(0);
                } catch (Exception parseEx) {
                    continue; // partial json, keep buffering
                }
                if (resp == null) {
                    continue;
                }
                if (resp.getUsage() != null) {
                    tokenHolder[0] = resp.getUsage().getPromptTokens();
                    tokenHolder[1] = resp.getUsage().getCompletionTokens();
                }
                if (!CollectionUtils.isEmpty(resp.getChoices()) && resp.getChoices().get(0).getDelta() != null) {
                    String content = resp.getChoices().get(0).getDelta().getContent();
                    if (StringUtils.isNotEmpty(content)) {
                        totalResult.append(content);
                        buffer.append(content);
                        long now = System.currentTimeMillis();
                        if ((buffer.length() > 0 && now - lastFlushMs >= 100) || buffer.length() > 200) {
                            sendStream(emitter, "text_delta", buffer.toString(), false);
                            buffer.setLength(0);
                            lastFlushMs = now;
                        }
                    }
                }
            }
        }
        if (buffer.length() > 0) {
            sendStream(emitter, "text_delta", buffer.toString(), false);
        }
        if (totalResult.length() == 0) {
            throw new IllegalStateException("LLM 返回空内容");
        }
    }

    /** 解析尾部 trace_index：容忍 ```json 围栏与首尾杂音 */
    private JSONArray parseTraceIndex(String traceJson) {
        String cleaned = traceJson
                .replaceAll("```json\\s*", "")
                .replaceAll("```", "")
                .trim();
        try {
            JSONArray array = JSON.parseArray(cleaned);
            return array != null ? array : new JSONArray();
        } catch (Exception ignore) {
        }
        int start = cleaned.indexOf('[');
        int end = cleaned.lastIndexOf(']');
        if (start >= 0 && end > start) {
            try {
                JSONArray array = JSON.parseArray(cleaned.substring(start, end + 1));
                return array != null ? array : new JSONArray();
            } catch (Exception ignore) {
            }
        }
        return new JSONArray();
    }

    private List<ChipCompareTraceDO> buildTraces(
            Integer recordId,
            JSONArray traceIndex,
            List<String> chipPartNumbers,
            List<PdfParsedContentDTO> parsedContents) {
        List<ChipCompareTraceDO> traces = new ArrayList<>();
        if (traceIndex == null) {
            return traces;
        }
        var sourceIndex = chipCompareTraceVerifyService.buildSourceIndex(chipPartNumbers, parsedContents);
        for (int i = 0; i < traceIndex.size(); i++) {
            JSONObject item = traceIndex.getJSONObject(i);
            if (item == null) {
                continue;
            }
            ChipCompareTraceDO trace = new ChipCompareTraceDO();
            trace.setRecordId(recordId);
            trace.setParamName(StringUtils.defaultIfBlank(item.getString("param"), "unknown"));
            trace.setParamCategory(item.getString("param_category"));
            JSONArray chips = item.getJSONArray("chips");
            var verify = chipCompareTraceVerifyService.verifyAndEnrich(chips, sourceIndex);
            trace.setChipsTrace(JSON.toJSONString(chips == null ? new JSONArray() : chips));
            trace.setDiffLevel(item.getString("diff_level"));
            trace.setVerifyStatus(verify.getVerifyStatus());
            trace.setConfidence(verify.getConfidence());
            traces.add(trace);
        }
        return traces;
    }

    public String buildCacheKey(List<String> chipPartNumbers, List<String> fileMd5List, String modelName, String language) {
        List<String> normalizedChips = chipPartNumbers.stream()
                .map(item -> StringUtils.defaultString(item).trim().toLowerCase())
                .sorted(Comparator.naturalOrder())
                .toList();
        List<String> normalizedMd5 = fileMd5List.stream()
                .map(item -> StringUtils.defaultString(item).trim().toLowerCase())
                .sorted(Comparator.naturalOrder())
                .toList();
        String source = String.join(",", normalizedChips) + "|" + String.join(",", normalizedMd5)
                + "|" + StringUtils.defaultString(modelName) + "|" + StringUtils.defaultString(language);
        return FileMd5Util.md5Hex(source.getBytes(StandardCharsets.UTF_8));
    }

    private void writeFailedRecord(Integer userId, ChipAnalyzeRequest request, byte status, String prompt, int duration) {
        try {
            ChipCompareRecordDO record = new ChipCompareRecordDO();
            record.setUserId(userId);
            List<String> chips = request.getChipPartNumberList();
            record.setFirstChipPartNumber(chips.get(0));
            record.setSecondChipPartNumber(chips.size() > 1 ? chips.get(1) : chips.get(0));
            record.setFileList(String.valueOf(request.getFileList()));
            record.setStatus(status);
            record.setPrompt(prompt);
            record.setApiSupplier("");
            record.setModel(request.getModelName());
            record.setInputTokens(0);
            record.setOutputTokens(0);
            record.setCost(BigDecimal.ZERO);
            record.setDuration(duration);
            record.setResult("");
            record.setCacheKey("");
            record.setChipPartNumbers(JSON.toJSONString(chips));
            record.setLanguage(StringUtils.defaultIfBlank(request.getLanguage(), "zh"));
            record.setCreateTime(Date.from(Instant.now()));
            record.setModifyTime(Date.from(Instant.now()));
            chipCompareRecordRepository.addRecord(record);
        } catch (Exception e) {
            log.warn("write failed record error: {}", e.getMessage());
        }
    }

    private void fillDefaults(ChipAnalyzeRequest request) {
        if (StringUtils.isBlank(request.getLanguage())) {
            request.setLanguage("zh");
        }
        if (StringUtils.isBlank(request.getModelName())) {
            request.setModelName(DEFAULT_MODEL);
        }
    }

    private void validateRequest(ChipAnalyzeRequest request) {
        if (request.getFileList() == null || request.getChipPartNumberList() == null) {
            throw new IllegalArgumentException("fileList/chipPartNumberList is required");
        }
        if (request.getFileList().size() != request.getChipPartNumberList().size()) {
            throw new IllegalArgumentException("fileList size must equal chipPartNumberList size");
        }
        int size = request.getFileList().size();
        if (size < minChipCount || size > maxChipCount) {
            throw new IllegalArgumentException("chip count must be between " + minChipCount + " and " + maxChipCount);
        }
    }

    /** 生成对话 session 标题，e.g. "ADI-LTC1042 vs ADI-AD7606" */
    private static String buildSessionTitle(List<String> chipPartNumbers) {
        if (chipPartNumbers == null || chipPartNumbers.isEmpty()) {
            return Pin2PinWorkspaceService.DEFAULT_WORKSPACE_TITLE;
        }
        return String.join(" vs ", chipPartNumbers);
    }

    /**
     * Reuse an authorized Workspace session when {@code request.sessionId} is set;
     * otherwise create a new session (legacy compare entrypoints).
     */
    private Long resolveOrCreateSession(Integer userId, ChipAnalyzeRequest request) {
        String title = buildSessionTitle(request.getChipPartNumberList());
        Long requestedId = request.getSessionId();
        if (requestedId != null && requestedId > 0) {
            SessionDO existing = sessionRepository.getSessionById(requestedId);
            if (existing != null && Objects.equals(existing.getUserId(), Long.valueOf(userId))) {
                if (!Objects.equals(existing.getTitle(), title)) {
                    existing.setTitle(title);
                    sessionRepository.updateSession(existing);
                }
                return existing.getId();
            }
        }
        return sessionRepository.createSession(Long.valueOf(userId), title, UUID.randomUUID().toString());
    }

    private boolean isSuper(UserContext userContext) {
        return userContext.getAuthority() != null
                && userContext.getAuthority() == AuthorityEnum.SUPER.getCode();
    }

    private void checkBalance(Integer userId) {
        UserBalanceDO userBalance = userBalanceService.getUserBalance(userId);
        if (userBalance.getTotalBalance().compareTo(consumeAmount) < 0) {
            throw new IllegalArgumentException("余额不足，当前余额: " + userBalance.getTotalBalance() + "，需要: " + consumeAmount);
        }
    }

    private static int elapsed(long sinceMs) {
        return Math.toIntExact(System.currentTimeMillis() - sinceMs);
    }

    private void sendToolProgress(SseEmitter emitter, String toolName, String phase, String summary) {
        if (emitter == null) {
            return;
        }
        JSONObject ev = new JSONObject();
        ev.put("phase", phase);
        ev.put("toolName", toolName);
        ev.put("toolCallId", toolName + "-" + phase);
        ev.put("summary", summary);
        sendStream(emitter, "tool", ev.toJSONString(), false);
    }

    /**
     * 把最终 Markdown 拆成前端可安全渲染的块。叙述仍保留 Markdown；表格改为 headers/rows，
     * 前端使用 textContent 写入真实 table，不把模型产生的星号、HTML 或错位单元格带入 DOM。
     */
    private void sendReportModel(SseEmitter emitter, String markdown) {
        if (emitter == null) {
            return;
        }
        sendStream(emitter, "report_model", buildReportUiModel(markdown).toJSONString(), false);
    }

    private JSONObject buildReportUiModel(String markdown) {
        String report = StringUtils.defaultString(markdown).replace("\r\n", "\n").replace('\r', '\n');
        JSONObject model = new JSONObject();
        model.put("version", 1);
        model.put("markdown", report);
        JSONArray blocks = new JSONArray();
        String[] lines = report.split("\\n", -1);
        List<String> prose = new ArrayList<>();
        for (int i = 0; i < lines.length; i++) {
            if (i + 1 < lines.length && isMarkdownTableRow(lines[i]) && isMarkdownTableDivider(lines[i + 1])) {
                appendMarkdownBlock(blocks, prose);
                JSONObject table = new JSONObject();
                table.put("type", "table");
                JSONArray headers = new JSONArray();
                headers.addAll(parseMarkdownTableCells(lines[i]));
                table.put("headers", headers);
                JSONArray rows = new JSONArray();
                i += 2;
                while (i < lines.length && isMarkdownTableRow(lines[i])) {
                    List<String> cells = parseMarkdownTableCells(lines[i]);
                    if (cells.isEmpty()) {
                        break;
                    }
                    JSONArray row = new JSONArray();
                    row.addAll(cells);
                    rows.add(row);
                    i++;
                }
                i--; // for-loop 会推进到第一行非表格内容
                table.put("rows", rows);
                blocks.add(table);
            } else {
                prose.add(lines[i]);
            }
        }
        appendMarkdownBlock(blocks, prose);
        model.put("blocks", blocks);
        return model;
    }

    private void appendMarkdownBlock(JSONArray blocks, List<String> prose) {
        String text = String.join("\n", prose).trim();
        prose.clear();
        if (StringUtils.isBlank(text)) {
            return;
        }
        JSONObject block = new JSONObject();
        block.put("type", "markdown");
        block.put("markdown", text);
        blocks.add(block);
    }

    private boolean isMarkdownTableRow(String line) {
        if (StringUtils.isBlank(line)) {
            return false;
        }
        int pipes = 0;
        boolean escaped = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (ch == '|' && !escaped) {
                pipes++;
            }
            escaped = ch == '\\' && !escaped;
            if (ch != '\\') {
                escaped = false;
            }
        }
        return pipes >= 2;
    }

    private boolean isMarkdownTableDivider(String line) {
        List<String> cells = parseMarkdownTableCells(line);
        if (cells.isEmpty()) {
            return false;
        }
        for (String cell : cells) {
            if (!cell.trim().matches("^:?-{3,}:?$")) {
                return false;
            }
        }
        return true;
    }

    private List<String> parseMarkdownTableCells(String line) {
        String normalized = StringUtils.defaultString(line).trim();
        if (normalized.startsWith("|")) {
            normalized = normalized.substring(1);
        }
        if (normalized.endsWith("|")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        String[] rawCells = normalized.split("(?<!\\\\)\\|", -1);
        List<String> cells = new ArrayList<>(rawCells.length);
        for (String rawCell : rawCells) {
            cells.add(rawCell.replace("\\\\|", "|").trim());
        }
        return cells;
    }

    private void sendStream(SseEmitter emitter, String type, String content, boolean finished) {
        if (emitter == null) {
            return;
        }
        try {
            emitter.send(JSON.toJSONString(new LlmStreamResponse(type, content, finished)));
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private String getLanguageConstraint(String language) {
        if (StringUtils.isBlank(language) || "zh".equals(language)) {
            return "";
        }
        return switch (language) {
            case "en" ->
                    "# 🌐 Language Constraint:\n- Please output the analysis report in English.\n- Use English terminology for all technical terms.\n- Maintain the same Markdown structure but in English language.";
            case "ja" ->
                    "# 🌐 言語制約:\n- 分析レポートは日本語で出力してください。\n- すべての技術用語は日本語で記述してください。\n- 同じMarkdown構造を維持し、日本語で出力してください。";
            case "ko" ->
                    "# 🌐 언어 제약:\n- 분석 보고서를 한국어로 출력해 주세요.\n- 모든 기술 용어는 한국어로 작성해 주세요.\n- 동일한 Markdown 구조를 유지하고 한국어로 출력해 주세요.";
            case "fr" ->
                    "# 🌐 Contrainte linguistique:\n- Veuillez produire le rapport d'analyse en français.\n- Utilisez la terminologie française pour tous les termes techniques.\n- Maintenez la même structure Markdown mais en langue française.";
            case "de" ->
                    "# 🌐 Sprachbeschränkung:\n- Bitte geben Sie den Analysebericht auf Deutsch aus.\n- Verwenden Sie deutsche Terminologie für alle technischen Begriffe.\n- Behalten Sie die gleiche Markdown-Struktur bei, aber in deutscher Sprache.";
            default -> "";
        };
    }

    public static final String DEFAULT_USER_PROMPT_TEMPLATE = """
            你是一个专业芯片选型分析工程师，负责批量撰写高质量、格式统一的芯片 Pin2Pin 替代分析报告。

            # 📎 输入信息：
            你收到若干芯片的 datasheet 解析结果，包括型号、品牌、电气参数、功能描述、引脚定义和应用场景。

            以下是芯片的文本内容：

            %s

            # 🎯 分析目标：
            请针对这些芯片，进行结构化的 Pin2Pin 对比分析，最终输出为 Markdown 格式的技术报告，包括以下 6 大章节：

            ## 1. 产品定义和目标应用对比

            简要介绍每个芯片解决的问题、产品定位、目标应用领域。强调三者的共性与差异。

            ## 2. 封装与引脚布局对比（Pin-to-Pin表格）

            输出完整的引脚对照表，并说明是否可以物理 Pin2Pin 替代，是否需要修改 PCB，是否有功能不匹配的引脚。

            ## 3. 电气特性全面对比

            用表格列出关键电气参数（如输入电压、输出电流、Vos、PSRR、CMRR、带宽等），并逐项说明：
            - 哪个芯片性能最优 ✅
            - 哪个芯片存在短板 ⚠️
            - 是否可替代？是否存在风险？

            ## 4. 功能模块特性对比

            说明这些芯片的内部功能模块（如零漂移、双参考输入、抗PWM设计等）是否一致，以及它们在抗干扰、温漂、稳定性方面的差异。

            ## 5. 典型应用适配性分析（按场景分类）

            请列出三种应用场景：
            - 每种场景下推荐哪款芯片？
            - 替代建议是什么？用表格列出说明。

            ## 6. Pin2Pin替代可行性总结与风险分析

            总结这些芯片之间互相替代的可行性，列出：
            - 哪些方向可以完全替代 ✅
            - 哪些方向存在参数风险 ⚠️
            - 哪些方向存在封装、电压不兼容等问题 ❌
            - 总结表格 + 替代建议

            # ⚠️ 输出格式：

            - 采用 Markdown 结构
            - 使用清晰的标题（# / ## / ###）
            - 所有对比表格使用三列以上格式
            - 强调仅使用 **text**（星号内侧禁止空格），禁止 ** text**、**text **、** text **
            - 所有表格行均以 | 开始，第一列不得脱离表格
            - 不要遗漏任何芯片的结论
            - 输出必须结构清晰、逻辑严谨、数据支撑、工程落地可用

            # 要求
            - 只输出Pin2Pin 替代分析报告
            - 禁止输出任何与分析报告无关的内容
            - 不要出现：好的，作为一名专业芯片选型分析工程师，我将根据您提供的两份芯片Datasheet，为您撰写一份结构化的Pin2Pin替代分析报告。""";

    public static class PipelineResult {
        private final Integer recordId;
        private final boolean cacheHit;
        private final String report;

        public PipelineResult(Integer recordId, boolean cacheHit, String report) {
            this.recordId = recordId;
            this.cacheHit = cacheHit;
            this.report = report;
        }

        public Integer getRecordId() {
            return recordId;
        }

        public boolean isCacheHit() {
            return cacheHit;
        }

        public String getReport() {
            return report;
        }
    }
}
