package com.babata.chip.controller.rest;

import com.alibaba.fastjson.JSON;
import com.babata.chip.common.UserCache;
import com.babata.chip.common.UserContext;
import com.babata.chip.common.dto.ChipCompareRecordDTO;
import com.babata.chip.common.dto.ChipCompareTraceDTO;
import com.babata.chip.common.dto.ChipDetailDTO;
import com.babata.chip.common.dto.ChipSearchDTO;
import com.babata.chip.common.enums.AuthorityEnum;
import com.babata.chip.common.enums.StatusEnum;
import com.babata.chip.common.request.ChipAnalyzeRequest;
import com.babata.chip.common.request.ChipQaRequest;
import com.babata.chip.common.request.TraceNoteRequest;
import com.babata.chip.common.response.BaseResponse;
import com.babata.chip.common.response.LlmStreamResponse;
import com.babata.chip.converter.ChipCompareRecordConverter;
import com.babata.chip.converter.ChipCompareTraceConverter;
import com.babata.chip.repository.*;
import com.babata.chip.repository.entity.ChipComparePreheatTaskDO;
import com.babata.chip.repository.entity.ChipCompareRecordDO;
import com.babata.chip.repository.entity.ChipDO;
import com.babata.chip.repository.entity.Pin2PinDO;
import com.babata.chip.service.ChipCompareExportService;
import com.babata.chip.service.ChipComparePipelineService;
import com.babata.chip.service.ChipComparePreheatService;
import com.babata.chip.service.ChipQaService;
import com.babata.chip.service.UserBalanceService;
import com.babata.chip.util.DateUtil;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.util.CollectionUtils;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static com.babata.chip.util.ResponseUtil.*;

@RestController
public class ChipRestController {
    private static final Logger log = LoggerFactory.getLogger(ChipRestController.class);
    @Resource
    private ChipRepository chipRepository;

    @Resource
    private Pin2PinRepository pin2PinRepository;

    @Resource
    SessionRepository sessionRepository;

    @Resource
    MessageRepository messageRepository;

    @Resource
    private ChipQaService chipQaService;

    @Resource
    private ChipCompareRecordRepository chipCompareRecordRepository;

    @Resource
    private UserBalanceService userBalanceService;

    @Resource
    private ChipComparePipelineService chipComparePipelineService;

    @Resource
    private ChipCompareTraceRepository chipCompareTraceRepository;

    @Resource
    private ChipComparePreheatService chipComparePreheatService;

    @Resource
    private ChipCompareExportService chipCompareExportService;

    @Resource(name = "sseTaskExecutor")
    private java.util.concurrent.Executor sseTaskExecutor;

    private SseEmitter newSseEmitter(String tag) {
        // 600s：覆盖大 PDF 本地解析与 pi 生成的叠加时延
        SseEmitter emitter = new SseEmitter(600_000L);
        emitter.onTimeout(() -> log.warn("SSE timeout: {}", tag));
        emitter.onError(e -> log.warn("SSE error: {}, {}", tag, e.getMessage()));
        return emitter;
    }

    @GetMapping("/api/chip/search")
    public BaseResponse searchChip(@RequestParam("keyword") String keyword) {
        if (keyword == null || keyword.isEmpty()) {
            return buildSuccessResponse();
        }
        List<ChipDO> chipDOList = chipRepository.getChipsByPartNumber(keyword);
        ChipSearchDTO dto = new ChipSearchDTO();
        dto.setChips(chipDOList);
        return buildSuccessResponse(dto);
    }

    @GetMapping("/api/chip/search/fuzzy")
    public BaseResponse searchChipFuzzy(@RequestParam("keyword") String keyword) {
        if (keyword == null || keyword.isEmpty()) {
            return buildSuccessResponse();
        }
        List<ChipDO> chipDOList = chipRepository.getChipsByPartNumberFuzzy(keyword);
        ChipSearchDTO dto = new ChipSearchDTO();
        dto.setChips(chipDOList);
        return buildSuccessResponse(dto);
    }

    @GetMapping("/api/chip/detail")
    public BaseResponse chipDetail(@RequestParam("id") Long id) {
        if (id == null || id <= 0) {
            return buildSuccessResponse();
        }
        ChipDO chipDO = chipRepository.getChipById(id);
        List<Pin2PinDO> pin2PinDOS = pin2PinRepository.getPin2PinChipsByPartNumber(chipDO.getPartNumber());
        ChipDetailDTO dto = new ChipDetailDTO();
        dto.setChip(chipDO);
        dto.setPin2pins(pin2PinDOS);
        return buildSuccessResponse(dto);
    }

    // user
    @PostMapping("/api/chip/analyze")
    public BaseResponse analyze(@RequestBody ChipAnalyzeRequest request) throws IOException, InterruptedException {
        UserContext uc = UserCache.getUserContext();
        log.info("ChipRestController.analyzeChip, request: {}, username:{}", request, uc.getUsername());
        if (CollectionUtils.isEmpty(request.getFileList()) || request.getFileList().size() < 2) {
            return buildErrorResponse("fileList is empty");
        }
        // 非管理员限制频率、次数
        if (uc.getAuthority() != AuthorityEnum.SUPER.getCode()) {
            ChipCompareRecordDO latestRecord = chipCompareRecordRepository.getLastRecordByUserId(uc.getUserid());
            if (latestRecord != null) {
                Date lastDate = latestRecord.getModifyTime();
                long duration = DateUtil.getDateDiffSecs(lastDate, new Date());
                if (duration < 30) {
                    return buildErrorResponse("request too fast! please try again later!");
                }
            }
        }
        try {
            ChipComparePipelineService.PipelineResult result =
                    chipComparePipelineService.analyzeWithoutStream(request, uc, true);
            return buildSuccessResponse(result != null ? result.getReport() : "");
        } catch (Exception e) {
            log.error("analyzeChip error, userId: {}", uc.getUserid(), e);
            return buildErrorResponse(e.getMessage());
        }
    }

    // admin
    @PostMapping("/api/chip/analyze/stream")
    public SseEmitter chipCompareAnalyzeStream(@RequestBody ChipAnalyzeRequest request, HttpServletRequest httpServletRequest) throws IOException {
        UserContext uc = UserCache.getUserContext();
        log.info("ChipRestController.analyzeChip, request: {}, username:{}", request, uc.getUsername());
        SseEmitter emitter = newSseEmitter("analyze/stream");
        // 参数校验
        if (CollectionUtils.isEmpty(request.getFileList()) || request.getFileList().size() < 2) {
            LlmStreamResponse r = new LlmStreamResponse("error", "fileList is empty or not enough!", true);
            emitter.send(JSON.toJSONString(r));
            emitter.complete();
            return emitter;
        }
        // 非管理员限制频率、次数
        if (uc.getAuthority() != AuthorityEnum.SUPER.getCode()) {
            ChipCompareRecordDO latestRecord = chipCompareRecordRepository.getLastRecordByUserId(uc.getUserid());
            if (latestRecord != null) {
                Date lastDate = latestRecord.getModifyTime();
                long duration = DateUtil.getDateDiffSecs(lastDate, new Date());
                if (duration < 30) {
                    LlmStreamResponse r = new LlmStreamResponse("error", "request too fast! please try again later!", true);
                    emitter.send(JSON.toJSONString(r));
                    emitter.complete();
                    return emitter;
                }
            }
        }
        // 异步处理：统一走 pipeline（优先 pi，不可用时自动回退 DeepSeek；含缓存/溯源/扣费）
        CompletableFuture.runAsync(() -> {
            try {
                chipComparePipelineService.analyzeWithStream(emitter, request, uc);
                emitter.complete();
            } catch (Exception e) {
                log.error("analyzeChip error, userId: {}, request: {}", uc.getUserid(), JSON.toJSONString(request), e);
                try {
                    LlmStreamResponse errorResponse = new LlmStreamResponse("error", e.getMessage(), true);
                    emitter.send(JSON.toJSONString(errorResponse));
                } catch (Exception ignored) {
                }
                emitter.complete();
            }
        }, sseTaskExecutor);
        return emitter;
    }

    @PostMapping("/api/chip/qa/stream")
    public SseEmitter chipQaStream(@RequestBody ChipQaRequest request) {
        UserContext uc = UserCache.getUserContext();
        SseEmitter emitter = newSseEmitter("qa/stream");
        CompletableFuture.runAsync(() -> {
            try {
                chipQaService.askWithStream(emitter, request, uc);
                emitter.complete();
            } catch (Exception e) {
                log.error("chipQaStream error, userId={}", uc.getUserid(), e);
                try {
                    emitter.send(JSON.toJSONString(new LlmStreamResponse("error", e.getMessage(), true)));
                } catch (Exception ignored) {
                }
                emitter.complete();
            }
        }, sseTaskExecutor);
        return emitter;
    }

    @PostMapping("/api/chip/message/feedback")
    public BaseResponse messageFeedback(@RequestBody Map<String, Object> request) {
        UserContext uc = UserCache.getUserContext();
        if (request == null) {
            return buildErrorResponse("invalid request");
        }
        Object messageIdObj = request.get("messageId");
        if (!(messageIdObj instanceof Number)) {
            return buildErrorResponse("invalid messageId");
        }
        Object feedbackObj = request.get("feedback");
        if (!(feedbackObj instanceof Number)) {
            return buildErrorResponse("invalid feedback");
        }
        Long messageId = ((Number) messageIdObj).longValue();
        int feedback = ((Number) feedbackObj).intValue();
        if (feedback != 1 && feedback != -1 && feedback != 0) {
            return buildErrorResponse("invalid feedback");
        }
        boolean ok = messageRepository.setFeedbackIfOwner(messageId, Long.valueOf(uc.getUserid()), feedback);
        if (!ok) {
            return buildErrorResponse("消息不存在或无权限");
        }
        return buildSuccessResponse(null);
    }

    @GetMapping("/api/chip/qa/quota")
    public BaseResponse chipQaQuota() {
        UserContext uc = UserCache.getUserContext();
        return buildSuccessResponse(chipQaService.getQuota(uc));
    }

    @GetMapping("/api/chip/compare/records")
    public BaseResponse getChipCompareRecord(
            @RequestParam(defaultValue = "1") Integer pageNum,
            @RequestParam(defaultValue = "10") Integer pageSize) {
        Integer userId = UserCache.getUserContext().getUserid();
        List<ChipCompareRecordDO> res = chipCompareRecordRepository.getRecordsWithPagination(userId, pageNum, pageSize);
        List<ChipCompareRecordDTO> recordDTOS = ChipCompareRecordConverter.convert2DTOList(res);
        long total = chipCompareRecordRepository.getRecordCountByUserId(userId);
        return buildSuccessPageResponse(pageNum, pageSize, (int) total, recordDTOS);
    }

    @GetMapping("/api/chip/compare/result")
    public ResponseEntity<byte[]> getMarkdownResult(@RequestParam("id") Integer id, @RequestParam("type") String type) {
        try {
            // 1. 从数据库读取 Markdown 文本内容
            Integer userId = UserCache.getUserContext().getUserid();
            ChipCompareRecordDO recordDO = chipCompareRecordRepository.getRecordById(id);
            if (recordDO == null) {
                return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
            }
            if (!Objects.equals(recordDO.getUserId(), userId)) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
            }
            if (!Objects.equals(recordDO.getStatus(), StatusEnum.VALID.getCode())) {
                return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
            }
            String markdownContent = recordDO.getResult();
            markdownContent = markdownContent.replaceAll("```markdown\\s*([\\s\\S]*?)\\s*```", "$1").trim();

            // 2. 将 Markdown 内容转换为字节数组
            byte[] fileBytes = markdownContent.getBytes(StandardCharsets.UTF_8);

            // 3. 构建 HTTP 响应
            String filename = "chip_compare" + id + ".md";
            if (type == null || Objects.equals(type, "md")) {
                filename = recordDO.getFirstChipPartNumber() + "_" + recordDO.getSecondChipPartNumber() + ".md";
            } else if (Objects.equals(type, "txt")) {
                filename = recordDO.getFirstChipPartNumber() + "_" + recordDO.getSecondChipPartNumber() + ".txt";
            }

            HttpHeaders headers = new HttpHeaders();
            headers.add(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=" + filename);
            headers.add(HttpHeaders.CONTENT_TYPE, "text/markdown; charset=UTF-8");

            // 返回文件字节流
            return new ResponseEntity<>(fileBytes, headers, HttpStatus.OK);
        } catch (Exception e) {
            log.error("downloadMarkdownFile error: ", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    @PostMapping("/api/ai/session")
    public BaseResponse createSession(@RequestParam("sessionTitle") String sessionTitle) {
        Integer userId = UserCache.getUserContext().getUserid();
        if (StringUtils.isBlank(sessionTitle)) {
            sessionTitle = "新会话";
        }
        Long sessionId = sessionRepository.createSession(Long.valueOf(userId), sessionTitle, UUID.randomUUID().toString());
        return buildSuccessResponse(sessionId);
    }

    @GetMapping("/api/chip/compare/records/all")
    public BaseResponse getAllChipCompareRecords(@RequestParam(defaultValue = "1") Integer pageNum,
                                                 @RequestParam(defaultValue = "10") Integer pageSize) {
        // 检查管理员权限
        UserContext uc = UserCache.getUserContext();
        if (uc.getAuthority() != AuthorityEnum.SUPER.getCode()) {
            return buildErrorResponse("权限不足");
        }

        List<ChipCompareRecordDO> res = chipCompareRecordRepository.getAllRecordsWithPagination(pageNum, pageSize);
        List<ChipCompareRecordDTO> recordDTOS = ChipCompareRecordConverter.convert2DTOList(res);
        long total = chipCompareRecordRepository.getAllRecordCount();
        return buildSuccessPageResponse(pageNum, pageSize, (int) total, recordDTOS);
    }

    @PostMapping("/api/admin/chip/compare/preheat")
    public BaseResponse preheat(@RequestBody ChipAnalyzeRequest request) {
        UserContext uc = UserCache.getUserContext();
        if (uc.getAuthority() != AuthorityEnum.SUPER.getCode()) {
            return buildErrorResponse("权限不足");
        }
        String taskId = chipComparePreheatService.submitTask(request, uc.getUserid());
        return buildSuccessResponse(taskId);
    }

    @GetMapping("/api/admin/chip/compare/preheat/{taskId}")
    public BaseResponse preheatStatus(@PathVariable("taskId") String taskId) {
        UserContext uc = UserCache.getUserContext();
        if (uc.getAuthority() != AuthorityEnum.SUPER.getCode()) {
            return buildErrorResponse("权限不足");
        }
        ChipComparePreheatTaskDO taskDO = chipComparePreheatService.getTask(taskId);
        if (taskDO == null) {
            return buildErrorResponse("task not found");
        }
        return buildSuccessResponse(taskDO);
    }

    @PostMapping("/api/chip/compare/trace/{traceId}/note")
    public BaseResponse updateTraceNote(@PathVariable("traceId") Long traceId, @RequestBody TraceNoteRequest request) {
        UserContext uc = UserCache.getUserContext();
        Integer userId = uc.getUserid();
        if (traceId == null || traceId <= 0) {
            return buildErrorResponse("invalid trace id");
        }
        if (request == null) {
            return buildErrorResponse("invalid request");
        }
        if (request.getNoteContent() != null && request.getNoteContent().length() > 1000) {
            return buildErrorResponse("note is too long");
        }
        var trace = chipCompareTraceRepository.getById(traceId);
        if (trace == null) {
            return buildErrorResponse("trace not found");
        }
        ChipCompareRecordDO recordDO = chipCompareRecordRepository.getRecordById(trace.getRecordId());
        if (recordDO == null) {
            return buildErrorResponse("record not found");
        }
        if (!Objects.equals(recordDO.getUserId(), userId) && uc.getAuthority() != AuthorityEnum.SUPER.getCode()) {
            return buildErrorResponse("record not found");
        }
        int affected = chipCompareTraceRepository.updateDiffNote(traceId, request.getNoteContent());
        if (affected <= 0) {
            return buildErrorResponse("trace not found");
        }
        return buildSuccessResponse();
    }

    @GetMapping("/api/chip/compare/{recordId}/traces")
    public BaseResponse getTraces(@PathVariable("recordId") Integer recordId) {
        UserContext uc = UserCache.getUserContext();
        Integer userId = uc.getUserid();
        ChipCompareRecordDO recordDO = chipCompareRecordRepository.getRecordById(recordId);
        if (recordDO == null) {
            return buildErrorResponse("record not found");
        }
        if (!Objects.equals(recordDO.getUserId(), userId) && uc.getAuthority() != AuthorityEnum.SUPER.getCode()) {
            return buildErrorResponse("record not found");
        }
        List<ChipCompareTraceDTO> traces = ChipCompareTraceConverter.toDtoList(chipCompareTraceRepository.listByRecordId(recordId));
        return buildSuccessResponse(traces);
    }

    @GetMapping("/api/chip/compare/export")
    public ResponseEntity<byte[]> export(
            @RequestParam("id") Integer recordId,
            @RequestParam("format") String format,
            @RequestParam(value = "templateId", required = false) Integer templateId) {
        Integer userId = UserCache.getUserContext().getUserid();
        try {
            ChipCompareExportService.ExportResult exportResult = chipCompareExportService.export(recordId, format, templateId, userId);
            HttpHeaders headers = new HttpHeaders();
            headers.add(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=" + exportResult.getFileName());
            headers.add(HttpHeaders.CONTENT_TYPE, exportResult.getContentType());
            return new ResponseEntity<>(exportResult.getData(), headers, HttpStatus.OK);
        } catch (Exception e) {
            log.error("export compare failed, recordId={}", recordId, e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    @GetMapping("/api/chip/compare/count")
    public BaseResponse getChipCompareCount() {
        long count = 1000;
        // 当数值达到1000+时，使用新的计算逻辑
        try {
            // 设置12.1日期（假设为2025年12月1日）
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd");
            Date targetDate = sdf.parse("2025-12-01");
            Date currentDate = new Date();

            // 计算距离12.1的天数
            long daysDiff = Math.abs(currentDate.getTime() - targetDate.getTime()) / (1000 * 60 * 60 * 24);

            // 计算平均每小时增加2的数值（从12.1到当前时间的小时数 * 2）
            long hoursDiff = Math.abs(currentDate.getTime() - targetDate.getTime()) / (1000 * 60 * 60);
            long hourlyIncrease = hoursDiff * 2;

            // 新的计算逻辑：距离12.1的天数 * 100 + 平均每小时增加5的数值
            count = daysDiff * 100 + hourlyIncrease;
        } catch (ParseException e) {
            log.error("解析日期失败，使用默认值", e);
        }
        return buildSuccessResponse(count);
    }
}
