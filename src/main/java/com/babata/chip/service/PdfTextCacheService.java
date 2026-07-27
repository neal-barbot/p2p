package com.babata.chip.service;

import com.babata.chip.common.result.ChipPdfResult;
import com.babata.chip.repository.PdfTextCacheRepository;
import com.babata.chip.repository.entity.PdfTextCacheDO;
import com.babata.chip.util.FileMd5Util;
import com.babata.chip.util.PDFProcessor;
import jakarta.annotation.Resource;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class PdfTextCacheService {
    private static final Logger log = LoggerFactory.getLogger(PdfTextCacheService.class);

    public static final byte STATUS_SUCCESS = 0;
    public static final byte STATUS_PARSING = 1;
    public static final byte STATUS_FAILED = 2;

    @Value("${files.path.pdf-file-path:/files/pdf/}")
    private String pdfFilePath;

    @Resource
    private PdfTextCacheRepository pdfTextCacheRepository;

    @Resource
    private PDFProcessor pdfProcessor;

    @Resource(name = "pdfWarmupExecutor")
    private java.util.concurrent.Executor pdfWarmupExecutor;

    private final ConcurrentHashMap<String, Object> parseLocks = new ConcurrentHashMap<>();

    public void warmupAsync(String fileName) {
        if (StringUtils.isBlank(fileName)) {
            return;
        }
        // 专用线程池：commonPool 在小核机器上并行度为 1，会让同批上传串行等待
        CompletableFuture.runAsync(() -> {
            try {
                getOrParse(fileName);
            } catch (Exception e) {
                log.warn("warmupAsync failed, fileName={}", fileName, e);
            }
        }, pdfWarmupExecutor);
    }

    public Map<String, Object> getStatus(String fileName) {
        Map<String, Object> result = new HashMap<>();
        result.put("fileName", fileName);
        try {
            String md5 = FileMd5Util.md5Hex(resolvePath(fileName));
            PdfTextCacheDO cached = pdfTextCacheRepository.getByFileMd5(md5);
            if (cached == null) {
                result.put("parseStatus", "missing");
                return result;
            }
            result.put("parseStatus", statusLabel(cached.getStatus()));
            result.put("fileMd5", cached.getFileMd5());
            if (cached.getStatus() != null && cached.getStatus() == STATUS_FAILED) {
                result.put("errorMsg", cached.getErrorMsg());
            }
            return result;
        } catch (Exception e) {
            result.put("parseStatus", "missing");
            result.put("errorMsg", e.getMessage());
            return result;
        }
    }

    public String getOrParse(String fileName) throws Exception {
        String localPath = resolvePath(fileName);
        String md5 = FileMd5Util.md5Hex(localPath);

        PdfTextCacheDO cached = pdfTextCacheRepository.getByFileMd5(md5);
        if (cached != null && cached.getStatus() != null && cached.getStatus() == STATUS_SUCCESS
                && StringUtils.isNotBlank(cached.getTextContent())) {
            return cached.getTextContent();
        }

        Object lock = parseLocks.computeIfAbsent(md5, k -> new Object());
        synchronized (lock) {
            cached = pdfTextCacheRepository.getByFileMd5(md5);
            if (cached != null && cached.getStatus() != null && cached.getStatus() == STATUS_SUCCESS
                    && StringUtils.isNotBlank(cached.getTextContent())) {
                return cached.getTextContent();
            }

            PdfTextCacheDO parsing = new PdfTextCacheDO();
            parsing.setFileMd5(md5);
            parsing.setFileName(fileName);
            parsing.setTextContent(null);
            parsing.setStatus(STATUS_PARSING);
            parsing.setErrorMsg(null);
            pdfTextCacheRepository.upsert(parsing);

            try {
                String text = pdfProcessor.extractTextFromPdf(localPath);
                PdfTextCacheDO success = new PdfTextCacheDO();
                success.setFileMd5(md5);
                success.setFileName(fileName);
                success.setTextContent(text);
                success.setStatus(STATUS_SUCCESS);
                success.setErrorMsg(null);
                pdfTextCacheRepository.upsert(success);
                return text;
            } catch (Exception e) {
                PdfTextCacheDO failed = new PdfTextCacheDO();
                failed.setFileMd5(md5);
                failed.setFileName(fileName);
                failed.setTextContent(null);
                failed.setStatus(STATUS_FAILED);
                failed.setErrorMsg(StringUtils.abbreviate(e.getMessage(), 500));
                pdfTextCacheRepository.upsert(failed);
                throw e;
            } finally {
                parseLocks.remove(md5);
            }
        }
    }

    public List<ChipPdfResult> getOrParseMultiple(List<String> fileNames, List<String> chipPartNumbers) throws Exception {
        List<ChipPdfResult> results = new ArrayList<>();
        for (int i = 0; i < fileNames.size(); i++) {
            String fileName = fileNames.get(i);
            String chipPartNumber = chipPartNumbers != null && i < chipPartNumbers.size()
                    ? chipPartNumbers.get(i) : fileName;
            ChipPdfResult result = new ChipPdfResult();
            result.setChipModel(chipPartNumber);
            result.setPdfPath(resolvePath(fileName));
            result.setTextContent(getOrParse(fileName));
            results.add(result);
        }
        return results;
    }

    private String resolvePath(String fileName) {
        return System.getProperty("user.dir") + pdfFilePath + fileName;
    }

    /** 计算上传文件的内容 MD5（compare 缓存 key 用） */
    public String getFileMd5(String fileName) throws java.io.IOException {
        return FileMd5Util.md5Hex(resolvePath(fileName));
    }

    private String statusLabel(Byte status) {
        if (status == null) {
            return "missing";
        }
        return switch (status) {
            case STATUS_SUCCESS -> "ready";
            case STATUS_PARSING -> "parsing";
            case STATUS_FAILED -> "failed";
            default -> "missing";
        };
    }
}
