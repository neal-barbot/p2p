package com.babata.chip.service;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.babata.chip.common.UserContext;
import com.babata.chip.common.enums.AuthorityEnum;
import com.babata.chip.common.enums.StatusEnum;
import com.babata.chip.common.request.ChipQaRequest;
import com.babata.chip.common.response.LlmStreamResponse;
import com.babata.chip.common.response.deepseek.DeepSeekResponse;
import com.babata.chip.repository.MessageRepository;
import com.babata.chip.repository.QaDailyQuotaRepository;
import com.babata.chip.repository.SessionRepository;
import com.babata.chip.repository.entity.MessageDO;
import com.babata.chip.repository.entity.QaDailyQuotaDO;
import com.babata.chip.repository.entity.SessionDO;
import com.babata.chip.repository.entity.UserBalanceDO;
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
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;

@Service
public class ChipQaService {
    private static final Logger log = LoggerFactory.getLogger(ChipQaService.class);

    @Value("${deepseek.base-url:https://api.deepseek.com/chat/completions}")
    private String deepSeekApiUrl;

    /** DeepSeek 回退路径密钥，走 DEEPSEEK_API_KEY 环境变量，不再硬编码 */
    @Value("${deepseek.api-key:}")
    private String deepSeekApiKey;

    /** 共享 HttpClient：每次请求新建会各带一套连接池 + selector 线程 */
    private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
            .connectTimeout(java.time.Duration.ofSeconds(20))
            .build();

    private static final String DEFAULT_MODEL = "deepseek-v4-flash";
    private static final int MAX_HISTORY = 8;
    private static final int MAX_TEXT_PER_CHIP = 200_000;
    /** DeepSeek 回退时注入 prompt 的 datasheet 总字符上限 */
    private static final int MAX_TOTAL_CONTEXT = 80_000;
    /** 单条历史消息最大字符数（compare 报告可能数万字，需截断防撑爆 context） */
    private static final int MAX_HISTORY_MSG_CHARS = 20_000;
    /** 历史消息总字符数上限，超出则从最早的开始丢弃 */
    private static final int MAX_HISTORY_TOTAL_CHARS = 60_000;

    @Value("${chip.qa.free-daily-limit:20}")
    private Integer freeDailyLimit;

    @Value("${chip.qa.consume-amount:0.001}")
    private BigDecimal consumeAmount;

    @Value("${chip.compare.pi.qa-extension-path:/home/chip/.pi/extensions/chip-qa.ts}")
    private String piQaExtensionPath;

    @Value("${chip.compare.pi.tools-extension-path:/home/chip/.pi/extensions/chip-datasheet-tools.ts}")
    private String piToolsExtensionPath;

    @Value("${chip.compare.pi.enabled:true}")
    private boolean piEnabled;

    @Resource
    private QaDailyQuotaRepository qaDailyQuotaRepository;

    @Resource
    private SessionRepository sessionRepository;

    @Resource
    private MessageRepository messageRepository;

    @Resource
    private PdfTextCacheService pdfTextCacheService;

    @Resource
    private PdfParseCacheService pdfParseCacheService;

    @Resource
    private UserBalanceService userBalanceService;

    @Resource
    private PiAgentService piAgentService;

    public Map<String, Object> getQuota(UserContext userContext) {
        Map<String, Object> map = new HashMap<>();
        map.put("consumeAmount", consumeAmount);
        if (isUnlimited(userContext)) {
            map.put("freeDailyLimit", -1);
            map.put("usedCount", 0);
            map.put("remainingFree", -1);
            map.put("unlimited", true);
            return map;
        }
        Integer userId = userContext.getUserid();
        int used = getUsedCount(userId);
        int remaining = Math.max(0, freeDailyLimit - used);
        map.put("freeDailyLimit", freeDailyLimit);
        map.put("usedCount", used);
        map.put("remainingFree", remaining);
        map.put("unlimited", false);
        return map;
    }

    private boolean isUnlimited(UserContext userContext) {
        return userContext != null
                && userContext.getAuthority() != null
                && userContext.getAuthority() == AuthorityEnum.SUPER.getCode();
    }

    public Long askWithStream(SseEmitter emitter, ChipQaRequest request, UserContext userContext) throws Exception {
        Integer userId = userContext.getUserid();
        if (request == null || StringUtils.isBlank(request.getQuestion())) {
            send(emitter, "error", "问题不能为空", true);
            return null;
        }
        if (StringUtils.isBlank(request.getModelName())) {
            request.setModelName(DEFAULT_MODEL);
        }
        if (StringUtils.isBlank(request.getLanguage())) {
            request.setLanguage("zh");
        }

        Boolean useFree = prepareBilling(userContext, emitter);
        if (useFree == null) {
            return null;
        }
        boolean unlimited = isUnlimited(userContext);

        Long sessionId = request.getSessionId();
        if (sessionId == null || sessionId <= 0) {
            sessionId = sessionRepository.createSession(Long.valueOf(userId),
                    "QA: " + StringUtils.abbreviate(request.getQuestion(), 40),
                    UUID.randomUUID().toString());
        } else {
            SessionDO session = sessionRepository.getSessionById(sessionId);
            if (session == null || !Objects.equals(session.getUserId(), Long.valueOf(userId))) {
                send(emitter, "error", "会话不存在", true);
                return null;
            }
        }

        send(emitter, "session", String.valueOf(sessionId), false);

        Map<String, String> chipTexts = loadChipTexts(
                request.getFileList(),
                request.getChipPartNumberList(),
                request.getParseRevisionIdList()
        );
        String contextBlock = buildContextBlock(chipTexts);
        messageRepository.addMessage(sessionId, Long.valueOf(userId), "user", request.getQuestion(),
                request.getModelName(), StatusEnum.VALID.getCode());

        StringBuilder total = new StringBuilder();
        boolean usedPi = false;

        if (piEnabled && piAgentService.isAvailableCached()) {
            final boolean[] streamedAny = {false};
            try {
                String piPrompt = buildPiQaPrompt(request, sessionId, contextBlock);
                log.info("QA trying pi extension={}", piQaExtensionPath);
                piAgentService.runStreamingWithResult(
                        java.util.List.of(piToolsExtensionPath, piQaExtensionPath),
                        piPrompt, request.getModelName(), delta -> {
                            try {
                                streamedAny[0] = true;
                                total.append(delta);
                                send(emitter, "message", delta, false);
                            } catch (Exception e) {
                                throw new RuntimeException(e);
                            }
                        }, chipTexts, toolEvent -> {
                            try {
                                send(emitter, "tool", toolEvent.toJSONString(), false);
                            } catch (Exception e) {
                                throw new RuntimeException(e);
                            }
                        }, null);
                usedPi = total.length() > 0;
                if (!usedPi) {
                    throw new IllegalStateException("pi returned empty answer");
                }
                log.info("QA pi success chars={}", total.length());
            } catch (Exception piEx) {
                log.warn("QA pi failed: {}", piEx.getMessage());
                if (streamedAny[0]) {
                    send(emitter, "error", "pi 调用失败: " + piEx.getMessage(), true);
                    return sessionId;
                }
                total.setLength(0);
            }
        }

        if (!usedPi) {
            if (StringUtils.isBlank(deepSeekApiKey)) {
                log.error("QA fallback unavailable: deepseek.api-key is not configured");
                send(emitter, "error", "模型服务未配置密钥，请联系管理员", true);
                return sessionId;
            }
            JSONObject body = buildRequestBody(request, sessionId, contextBlock);
            HttpRequest httpRequest = HttpRequest.newBuilder()
                    .uri(URI.create(deepSeekApiUrl))
                    .header("Authorization", "Bearer " + deepSeekApiKey)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body.toJSONString()))
                    .timeout(java.time.Duration.ofSeconds(180))
                    .build();

            HttpResponse<InputStream> response = HTTP_CLIENT.send(httpRequest, HttpResponse.BodyHandlers.ofInputStream());
            if (response.statusCode() != HttpStatus.OK.value()) {
                String errorBody;
                try (InputStream in = response.body()) {
                    errorBody = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                }
                log.error("QA LLM error status={} body={}", response.statusCode(), errorBody);
                send(emitter, "error", "模型调用失败: " + response.statusCode(), true);
                return sessionId;
            }

            // 必须显式 UTF-8：不带 charset 时用 JVM 默认编码，容器内 POSIX locale 下会把中文流式内容变成乱码
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(response.body(), StandardCharsets.UTF_8))) {
                String line;
                StringBuilder buffer = new StringBuilder();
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
                    buffer.append(line);
                    try {
                        DeepSeekResponse chunk = JSON.parseObject(buffer.toString(), DeepSeekResponse.class);
                        buffer.setLength(0);
                        if (chunk == null || CollectionUtils.isEmpty(chunk.getChoices())) {
                            continue;
                        }
                        String delta = chunk.getChoices().get(0).getDelta() != null
                                ? chunk.getChoices().get(0).getDelta().getContent() : null;
                        if (StringUtils.isNotBlank(delta)) {
                            total.append(delta);
                            send(emitter, "message", delta, false);
                        }
                    } catch (Exception parseEx) {
                        // partial json, keep buffering
                    }
                }
            }
        }

        Long assistantMessageId = messageRepository.addMessage(sessionId, Long.valueOf(userId), "assistant", total.toString(),
                request.getModelName(), StatusEnum.VALID.getCode());
        if (!unlimited) {
            commitBilling(userId, useFree);
        }
        send(emitter, "quota", JSON.toJSONString(getQuota(userContext)), false);
        send(emitter, "done", "{\"messageId\":" + assistantMessageId + "}", true);
        return sessionId;
    }

    /**
     * 取当前问题之前的历史消息（不含刚写入的 user 消息），按角色过滤并做长度保护：
     * 单条超长截断、总量超限丢弃最早的消息。compare 报告与 QA 同 session 时必需。
     */
    private List<MessageDO> priorTurnsForPrompt(Long sessionId) {
        List<MessageDO> history = messageRepository.getSessionMessages(sessionId);
        int start = Math.max(0, history.size() - MAX_HISTORY - 1);
        List<MessageDO> prior = history.size() <= 1 ? List.of() : history.subList(start, history.size() - 1);
        List<MessageDO> result = new ArrayList<>();
        int total = 0;
        for (MessageDO msg : prior) {
            if (!"user".equals(msg.getRole()) && !"assistant".equals(msg.getRole())) {
                continue;
            }
            String content = msg.getContent() == null ? "" : msg.getContent();
            if (content.length() > MAX_HISTORY_MSG_CHARS) {
                content = content.substring(0, MAX_HISTORY_MSG_CHARS) + "...（内容过长已截断）";
            }
            if (total + content.length() > MAX_HISTORY_TOTAL_CHARS) {
                break;
            }
            total += content.length();
            MessageDO copy = new MessageDO();
            copy.setRole(msg.getRole());
            copy.setContent(content);
            result.add(copy);
        }
        return result;
    }

    private String buildPiQaPrompt(ChipQaRequest request, Long sessionId, String contextBlock) {
        StringBuilder sb = new StringBuilder();
        // pi 路径：不把 datasheet 全文塞进 system，改走上下文文件 + datasheet_* 工具
        sb.append(buildPiSystemPrompt(!StringUtils.isBlank(contextBlock), request.getLanguage()));
        sb.append("\n\n");
        for (MessageDO msg : priorTurnsForPrompt(sessionId)) {
            sb.append(msg.getRole()).append(": ").append(msg.getContent()).append("\n\n");
        }
        sb.append("user: ").append(request.getQuestion()).append("\n");
        sb.append("\n请直接回答上述 user 问题。不要复述提示词，不要输出 <file> 标签，不要输出工具调用旁白。");
        return sb.toString();
    }

    private String buildPiSystemPrompt(boolean hasDatasheets, String language) {
        StringBuilder sb = new StringBuilder();
        sb.append("你是专业的芯片选型与 Pin2Pin 替代分析助手。回答准确、简洁，必要时用 Markdown 表格。\n");
        if (hasDatasheets) {
            sb.append("用户已选择 datasheet，原文已存为本地上下文文件（见「上下文文件」清单）。");
            sb.append("请用 datasheet_ls / datasheet_grep / datasheet_read 按需查阅后再回答，不要编造参数。\n");
        } else {
            sb.append("当前用户未选择 datasheet 来源，可回答通用的芯片选型、Pin2Pin 方法与流程问题；");
            sb.append("若问题需要具体参数，请提示用户在左侧勾选并上传 PDF。\n");
        }
        if (StringUtils.isNotBlank(language) && !"zh".equals(language)) {
            sb.append("\n请使用语言代码 ").append(language).append(" 作答。");
        }
        return sb.toString();
    }

    /** @return true=用免费额度, false=扣费, null=拒绝 */
    private Boolean prepareBilling(UserContext userContext, SseEmitter emitter) throws Exception {
        if (isUnlimited(userContext)) {
            return true;
        }
        Integer userId = userContext.getUserid();
        int used = getUsedCount(userId);
        if (used < freeDailyLimit) {
            return true;
        }
        if (!hasEnoughBalance(userId)) {
            send(emitter, "error",
                    "今日免费问答次数已用完（" + freeDailyLimit + "次），余额不足无法继续（需 "
                            + consumeAmount + "），请充值后再试。", true);
            return null;
        }
        return false;
    }

    private void commitBilling(Integer userId, boolean useFree) {
        if (useFree) {
            incrementUsed(userId);
            return;
        }
        userBalanceService.consumeBalance(userId, "CHIP_QA_CONSUME_" + System.currentTimeMillis(), consumeAmount);
    }

    private boolean hasEnoughBalance(Integer userId) {
        UserBalanceDO balance = userBalanceService.getUserBalance(userId);
        return balance != null && balance.getTotalBalance().compareTo(consumeAmount) >= 0;
    }

    private int getUsedCount(Integer userId) {
        Date today = today();
        QaDailyQuotaDO row = qaDailyQuotaRepository.getByUserAndDate(userId, today);
        return row == null || row.getUsedCount() == null ? 0 : row.getUsedCount();
    }

    private void incrementUsed(Integer userId) {
        Date today = today();
        QaDailyQuotaDO row = qaDailyQuotaRepository.getByUserAndDate(userId, today);
        if (row == null) {
            row = new QaDailyQuotaDO();
            row.setUserId(userId);
            row.setQuotaDate(today);
            row.setUsedCount(1);
            qaDailyQuotaRepository.insert(row);
            return;
        }
        row.setUsedCount(row.getUsedCount() + 1);
        qaDailyQuotaRepository.updateUsedCount(row);
    }

    private Date today() {
        return Date.from(LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant());
    }

    /**
     * 加载各芯片 datasheet 文本（含截断与解析失败标记），key 为「芯片i：型号」。
     * 同一份数据既用于拼接 prompt 上下文，也作为 pi 的上下文文件传给扩展工具。
     */
    private Map<String, String> loadChipTexts(
            List<String> fileList,
            List<String> chipPartNumbers,
            List<String> parseRevisionIds
    ) {
        Map<String, String> chipTexts = new LinkedHashMap<>();
        if (CollectionUtils.isEmpty(fileList)) {
            return chipTexts;
        }
        for (int i = 0; i < fileList.size(); i++) {
            String fileName = fileList.get(i);
            String chip = chipPartNumbers != null && i < chipPartNumbers.size()
                    ? chipPartNumbers.get(i) : fileName;
            String key = "芯片" + (i + 1) + "：" + chip;
            try {
                String revisionId = parseRevisionIds != null && i < parseRevisionIds.size()
                        ? parseRevisionIds.get(i) : null;
                String text;
                if (PdfParseRevisionValidator.isSupportedRevisionId(revisionId)) {
                    var revision = pdfParseCacheService.getReadyRevision(fileName);
                    if (revision == null) {
                        throw new IllegalStateException("selected_parse_revision_unavailable");
                    }
                    text = revision.getMarkdownWithAnchors();
                } else {
                    text = pdfTextCacheService.getOrParse(fileName);
                }
                if (text.length() > MAX_TEXT_PER_CHIP) {
                    text = text.substring(0, MAX_TEXT_PER_CHIP) + "...";
                }
                chipTexts.put(key, text);
            } catch (Exception e) {
                log.warn("load pdf text failed: {}", fileName, e);
                chipTexts.put(key, "（解析失败: " + e.getMessage() + "）");
            }
        }
        return chipTexts;
    }

    private String buildContextBlock(Map<String, String> chipTexts) {
        if (chipTexts == null || chipTexts.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        int total = 0;
        int i = 0;
        for (Map.Entry<String, String> entry : chipTexts.entrySet()) {
            i++;
            String text = entry.getValue();
            if (total + text.length() > MAX_TOTAL_CONTEXT) {
                int remain = MAX_TOTAL_CONTEXT - total;
                if (remain <= 0) {
                    break;
                }
                text = text.substring(0, remain) + "...";
            }
            sb.append(entry.getKey()).append("\n");
            sb.append("==== datasheet 原文 ====\n").append(text).append("\n\n");
            total += text.length();
        }
        return sb.toString();
    }

    private JSONObject buildRequestBody(ChipQaRequest request, Long sessionId, String contextBlock) {
        JSONObject body = new JSONObject();
        body.put("model", request.getModelName());
        body.put("temperature", 0.3);
        body.put("max_tokens", 4096);
        body.put("stream", true);
        if (request.getModelName() != null && request.getModelName().startsWith("deepseek-v4")) {
            JSONObject thinking = new JSONObject();
            thinking.put("type", "disabled");
            body.put("thinking", thinking);
        }

        JSONArray messages = new JSONArray();
        JSONObject system = new JSONObject();
        system.put("role", "system");
        system.put("content", buildSystemPrompt(contextBlock, request.getLanguage()));
        messages.add(system);

        List<MessageDO> prior = priorTurnsForPrompt(sessionId);
        for (MessageDO msg : prior) {
            if (!"user".equals(msg.getRole()) && !"assistant".equals(msg.getRole())) {
                continue;
            }
            JSONObject m = new JSONObject();
            m.put("role", msg.getRole());
            m.put("content", msg.getContent());
            messages.add(m);
        }
        JSONObject user = new JSONObject();
        user.put("role", "user");
        user.put("content", request.getQuestion());
        messages.add(user);

        body.put("messages", messages);
        return body;
    }

    private String buildSystemPrompt(String contextBlock, String language) {
        StringBuilder sb = new StringBuilder();
        sb.append("你是专业的芯片选型与 Pin2Pin 替代分析助手。回答准确、简洁，必要时用 Markdown 表格。\n");
        if (StringUtils.isNotBlank(contextBlock)) {
            sb.append("用户已提供以下 datasheet 解析文本，请优先依据这些内容回答，不要编造参数。\n\n");
            sb.append(contextBlock);
        } else {
            sb.append("当前用户未选择 datasheet 来源，可回答通用的芯片选型、Pin2Pin 方法与流程问题；");
            sb.append("若问题需要具体参数，请提示用户在左侧勾选并上传 PDF。\n");
        }
        if (StringUtils.isNotBlank(language) && !"zh".equals(language)) {
            sb.append("\n请使用语言代码 ").append(language).append(" 作答。");
        }
        return sb.toString();
    }

    private void send(SseEmitter emitter, String type, String content, boolean finished) throws Exception {
        if (emitter == null) {
            return;
        }
        emitter.send(JSON.toJSONString(new LlmStreamResponse(type, content, finished)));
    }
}
