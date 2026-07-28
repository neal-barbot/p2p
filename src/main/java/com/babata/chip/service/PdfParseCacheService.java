package com.babata.chip.service;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.babata.chip.common.dto.PdfParsedContentDTO;
import com.babata.chip.repository.PdfParseCacheRepository;
import com.babata.chip.repository.entity.PdfParseCacheDO;
import com.babata.chip.util.FileMd5Util;
import jakarta.annotation.Resource;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class PdfParseCacheService {
    private static final Logger log = LoggerFactory.getLogger(PdfParseCacheService.class);

    public static final byte STATUS_READY = 0;
    public static final byte STATUS_PARSING = 1;
    public static final byte STATUS_FAILED = 2;

    @Value("${files.path.pdf-file-path:/files/pdf/}")
    private String pdfFilePath;

    @Resource
    private PdfParseCacheRepository pdfParseCacheRepository;

    @Resource
    private PyMuPdf4LlmClient pyMuPdf4LlmClient;

    /** 按 Source 内容 MD5 分段加锁，防止并发重复生成同一 Parse Revision。 */
    private final ConcurrentHashMap<String, Object> parseLocks = new ConcurrentHashMap<>();

    /** 计算上传文件的内容 MD5（compare 缓存 key 用） */
    public String getFileMd5(String fileName) throws IOException {
        return FileMd5Util.md5Hex(resolvePath(fileName));
    }

    /**
     * PyMuPDF4LLM Parse Revision 状态：ready / parsing / failed / missing
     */
    public Map<String, Object> getStatus(String fileName) {
        Map<String, Object> result = new HashMap<>();
        result.put("fileName", fileName);
        result.put("engine", PdfParseRevisionValidator.CURRENT_ENGINE);
        try {
            String fileMd5 = getFileMd5(fileName);
            result.put("fileMd5", fileMd5);
            if (parseLocks.containsKey(fileMd5)) {
                result.put("parseStatus", "parsing");
                return result;
            }
            PdfParseCacheDO cached = pdfParseCacheRepository.getByFileMd5(fileMd5);
            if (cached == null) {
                result.put("parseStatus", "missing");
                return result;
            }
            if (isParseRevisionReady(cached)) {
                result.put("engine",
                        PdfParseRevisionValidator.engineOf(cached.getContentListJson()));
            }
            result.put("parseStatus", isParseRevisionReady(cached) ? "ready" : "missing");
            if (cached.getStatus() != null && cached.getStatus() == STATUS_FAILED) {
                result.put("errorMsg", "PyMuPDF4LLM Parse Revision failed");
            }
            return result;
        } catch (Exception e) {
            result.put("parseStatus", "missing");
            result.put("errorMsg", e.getMessage());
            return result;
        }
    }

    /** 已成功缓存的 Markdown；未就绪返回 null */
    public String getMarkdown(String fileName) throws IOException {
        String fileMd5 = getFileMd5(fileName);
        PdfParseCacheDO cached = pdfParseCacheRepository.getByFileMd5(fileMd5);
        if (!isParseRevisionReady(cached)) {
            return null;
        }
        return cached.getMarkdownWithAnchors();
    }

    /** 读取已锁定的结构化 Parse Revision；不会触发重新解析。 */
    public PdfParsedContentDTO getReadyRevision(String fileName) throws IOException {
        String fileMd5 = getFileMd5(fileName);
        PdfParseCacheDO cached = pdfParseCacheRepository.getByFileMd5(fileMd5);
        if (!isParseRevisionReady(cached)) {
            return null;
        }
        return toDto(cached);
    }

    public PdfParsedContentDTO getOrParse(String fileName, String chipPartNumber) throws Exception {
        String fileMd5 = getFileMd5(fileName);
        PdfParseCacheDO cached = pdfParseCacheRepository.getByFileMd5(fileMd5);
        if (isParseRevisionReady(cached)) {
            return toDto(cached);
        }

        Object lock = parseLocks.computeIfAbsent(fileMd5, k -> new Object());
        synchronized (lock) {
            try {
                cached = pdfParseCacheRepository.getByFileMd5(fileMd5);
                if (isParseRevisionReady(cached)) {
                    return toDto(cached);
                }

                String chip = StringUtils.defaultIfBlank(chipPartNumber, fileName);
                markParsing(fileMd5, fileName, chip);

                try {
                    Path localPdf = Path.of(resolvePath(fileName));
                    PdfParsedContentDTO parsed = pyMuPdf4LlmClient.parseByLocalFile(localPdf);
                    String anchoredMarkdown = injectAnchors(parsed.getMarkdownWithAnchors(), parsed.getContentListJson());
                    parsed.setMarkdownWithAnchors(anchoredMarkdown);

                    PdfParseCacheDO record = new PdfParseCacheDO();
                    record.setFileMd5(fileMd5);
                    record.setFileName(fileName);
                    record.setChipPartNumber(chip);
                    record.setMarkdownWithAnchors(anchoredMarkdown);
                    record.setContentListJson(parsed.getContentListJson());
                    record.setStatus(STATUS_READY);
                    pdfParseCacheRepository.upsert(record);

                    return parsed;
                } catch (Exception e) {
                    markFailed(fileMd5, fileName, chip);
                    throw e;
                }
            } finally {
                parseLocks.remove(fileMd5);
            }
        }
    }

    private void markParsing(String fileMd5, String fileName, String chipPartNumber) {
        PdfParseCacheDO record = new PdfParseCacheDO();
        record.setFileMd5(fileMd5);
        record.setFileName(fileName);
        record.setChipPartNumber(StringUtils.defaultIfBlank(chipPartNumber, fileName));
        record.setMarkdownWithAnchors("");
        record.setContentListJson(null);
        record.setStatus(STATUS_PARSING);
        pdfParseCacheRepository.upsert(record);
    }

    private void markFailed(String fileMd5, String fileName, String chipPartNumber) {
        try {
            PdfParseCacheDO record = new PdfParseCacheDO();
            record.setFileMd5(fileMd5);
            record.setFileName(fileName);
            record.setChipPartNumber(StringUtils.defaultIfBlank(chipPartNumber, fileName));
            record.setMarkdownWithAnchors("");
            record.setContentListJson(null);
            record.setStatus(STATUS_FAILED);
            pdfParseCacheRepository.upsert(record);
        } catch (Exception e) {
            log.warn("markFailed upsert error, fileMd5={}: {}", fileMd5, e.getMessage());
        }
    }

    private static String statusLabel(Byte status, String markdown) {
        if (status == null) {
            return "missing";
        }
        if (status == STATUS_READY && StringUtils.isNotBlank(markdown)) {
            return "ready";
        }
        if (status == STATUS_PARSING) {
            return "parsing";
        }
        if (status == STATUS_FAILED) {
            return "failed";
        }
        if (status == STATUS_READY) {
            return "missing";
        }
        return "missing";
    }

    static boolean isParseRevisionReady(PdfParseCacheDO cached) {
        if (cached == null
                || cached.getStatus() == null
                || cached.getStatus() != STATUS_READY
                || StringUtils.isBlank(cached.getMarkdownWithAnchors())
                || StringUtils.isBlank(cached.getContentListJson())) {
            return false;
        }
        try {
            PdfParseRevisionValidator.validate(
                    cached.getContentListJson(), PdfParseRevisionValidator.SUPPORTED_ENGINES);
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    private String resolvePath(String fileName) {
        return System.getProperty("user.dir") + pdfFilePath + fileName;
    }

    private static PdfParsedContentDTO toDto(PdfParseCacheDO cached) {
        PdfParsedContentDTO dto = new PdfParsedContentDTO();
        dto.setMarkdownWithAnchors(cached.getMarkdownWithAnchors());
        dto.setContentListJson(cached.getContentListJson());
        return dto;
    }

    private String injectAnchors(String fullMd, String contentListJson) {
        if (StringUtils.isBlank(contentListJson)) {
            return fullMd;
        }
        JSONArray array;
        try {
            array = JSON.parseArray(contentListJson);
        } catch (Exception e) {
            return fullMd;
        }
        if (array == null || array.isEmpty()) {
            return fullMd;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < array.size(); i++) {
            JSONObject item = array.getJSONObject(i);
            if (item == null) {
                continue;
            }
            Integer page = firstInt(item, "page", "page_idx", "page_no");
            Integer blockId = firstInt(item, "block_id", "id");
            String text = extractBlockText(item);
            if (StringUtils.isBlank(text)) {
                continue;
            }
            if (page == null) {
                page = 0;
            }
            if (blockId == null) {
                blockId = i;
            }
            sb.append("<!-- [Page ").append(page).append(", Block ").append(blockId).append("] -->\n");
            sb.append(text).append("\n\n");
        }
        if (sb.length() == 0) {
            return fullMd;
        }
        // 兜底：锚点重建后内容明显少于 full.md（说明 content_list 里有未识别的块类型），
        // 宁可丢锚点也不能丢参数表 —— 溯源校验会自动跳过无锚点内容
        if (StringUtils.isNotBlank(fullMd) && sb.length() < fullMd.length() / 2) {
            log.warn("injectAnchors shrank content too much ({} -> {}), keep full.md instead",
                    fullMd.length(), sb.length());
            return fullMd;
        }
        return sb.toString();
    }

    /**
     * 取一个 content_list 块的正文。
     * 兼容历史 MinerU 缓存：其 table / image / equation 块不用 text 字段：
     * 表格在 table_body（HTML），图片在 img_caption。datasheet 的参数几乎全在表格里，
     * 只认 text 会让重建后的 Markdown 丢掉整张参数表。
     */
    private String extractBlockText(JSONObject item) {
        String text = firstString(item, "text", "content", "raw_text", "md_content");
        String type = item.getString("type");
        StringBuilder sb = new StringBuilder();
        if (StringUtils.isNotBlank(text)) {
            sb.append(text);
        }
        appendJoined(sb, item, "table_caption");
        appendJoined(sb, item, "img_caption");
        String tableBody = firstString(item, "table_body", "html");
        if (StringUtils.isNotBlank(tableBody)) {
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append(tableBody);
        }
        appendJoined(sb, item, "table_footnote");
        appendJoined(sb, item, "img_footnote");
        if (sb.length() == 0 && StringUtils.isNotBlank(type)) {
            return null;
        }
        return sb.length() == 0 ? null : sb.toString();
    }

    /** content_list 里的 caption/footnote 是字符串数组（也兼容单字符串） */
    private void appendJoined(StringBuilder sb, JSONObject item, String key) {
        Object raw = item.get(key);
        if (raw == null) {
            return;
        }
        String joined;
        if (raw instanceof JSONArray arr) {
            StringBuilder parts = new StringBuilder();
            for (int i = 0; i < arr.size(); i++) {
                String s = arr.getString(i);
                if (StringUtils.isBlank(s)) {
                    continue;
                }
                if (parts.length() > 0) {
                    parts.append(' ');
                }
                parts.append(s.trim());
            }
            joined = parts.toString();
        } else {
            joined = String.valueOf(raw).trim();
        }
        if (StringUtils.isBlank(joined)) {
            return;
        }
        if (sb.length() > 0) {
            sb.append('\n');
        }
        sb.append(joined);
    }

    private Integer firstInt(JSONObject item, String... keys) {
        for (String key : keys) {
            Integer value = item.getInteger(key);
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    private String firstString(JSONObject item, String... keys) {
        for (String key : keys) {
            String value = item.getString(key);
            if (StringUtils.isNotBlank(value)) {
                return value;
            }
        }
        return null;
    }
}
