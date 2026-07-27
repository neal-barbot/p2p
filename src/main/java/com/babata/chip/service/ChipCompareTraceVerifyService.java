package com.babata.chip.service;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.babata.chip.common.dto.PdfParsedContentDTO;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class ChipCompareTraceVerifyService {

    public Map<String, Map<String, String>> buildSourceIndex(List<String> chipPartNumbers, List<PdfParsedContentDTO> parsedContents) {
        Map<String, Map<String, String>> sourceIndex = new HashMap<>();
        if (chipPartNumbers == null || parsedContents == null) {
            return sourceIndex;
        }
        int size = Math.min(chipPartNumbers.size(), parsedContents.size());
        for (int i = 0; i < size; i++) {
            String chip = normalizeChip(chipPartNumbers.get(i));
            PdfParsedContentDTO parsedContent = parsedContents.get(i);
            if (StringUtils.isBlank(chip) || parsedContent == null || StringUtils.isBlank(parsedContent.getContentListJson())) {
                continue;
            }
            JSONArray array;
            try {
                array = JSON.parseArray(parsedContent.getContentListJson());
            } catch (Exception e) {
                continue;
            }
            if (array == null || array.isEmpty()) {
                continue;
            }
            Map<String, String> blockMap = sourceIndex.computeIfAbsent(chip, item -> new HashMap<>());
            for (int j = 0; j < array.size(); j++) {
                JSONObject item = array.getJSONObject(j);
                if (item == null) {
                    continue;
                }
                Integer page = firstInt(item, "page", "page_idx", "page_no");
                Integer blockId = firstInt(item, "block_id", "id");
                String text = firstString(item, "text", "content", "raw_text", "md_content");
                if (page == null || blockId == null || StringUtils.isBlank(text)) {
                    continue;
                }
                blockMap.put(blockKey(page, blockId), text);
            }
        }
        return sourceIndex;
    }

    public TraceVerifySummary verifyAndEnrich(JSONArray chips, Map<String, Map<String, String>> sourceIndex) {
        if (chips == null || chips.isEmpty()) {
            return new TraceVerifySummary((byte) 0, null);
        }
        int total = chips.size();
        int matched = 0;
        for (int i = 0; i < chips.size(); i++) {
            JSONObject chipTrace = chips.getJSONObject(i);
            if (chipTrace == null) {
                continue;
            }
            VerifyResult verifyResult = verifySingle(chipTrace, sourceIndex);
            chipTrace.put("verify_status", verifyResult.matched ? 1 : 0);
            chipTrace.put("verify_score", verifyResult.score);
            if (StringUtils.isNotBlank(verifyResult.sourceText)) {
                chipTrace.put("verify_source_text", verifyResult.sourceText);
            }
            if (verifyResult.matched) {
                matched++;
            }
        }
        BigDecimal confidence = BigDecimal.valueOf((double) matched / total).setScale(2, RoundingMode.HALF_UP);
        byte verifyStatus;
        if (matched == total) {
            verifyStatus = 1;
        } else if (matched > 0) {
            verifyStatus = 2;
        } else {
            verifyStatus = 3;
        }
        return new TraceVerifySummary(verifyStatus, confidence);
    }

    private VerifyResult verifySingle(JSONObject chipTrace, Map<String, Map<String, String>> sourceIndex) {
        String chip = normalizeChip(chipTrace.getString("chip"));
        Map<String, String> blockMap = sourceIndex.get(chip);
        if (blockMap == null || blockMap.isEmpty()) {
            return new VerifyResult(false, 0d, null);
        }
        Integer page = firstInt(chipTrace, "page", "page_idx", "page_no");
        Integer blockId = firstInt(chipTrace, "block_id", "id");
        String rawText = firstString(chipTrace, "raw_text", "text", "value");
        if (page != null && blockId != null) {
            String sourceText = blockMap.get(blockKey(page, blockId));
            if (StringUtils.isNotBlank(sourceText)) {
                double score = matchScore(rawText, sourceText);
                return new VerifyResult(score >= 0.8d, score, sourceText);
            }
        }

        if (StringUtils.isBlank(rawText)) {
            return new VerifyResult(false, 0d, null);
        }
        String normalizedRaw = normalizeText(rawText);
        for (String sourceText : blockMap.values()) {
            String normalizedSource = normalizeText(sourceText);
            if (normalizedSource.contains(normalizedRaw) || normalizedRaw.contains(normalizedSource)) {
                return new VerifyResult(true, 0.85d, sourceText);
            }
        }
        return new VerifyResult(false, 0d, null);
    }

    private double matchScore(String rawText, String sourceText) {
        String normalizedRaw = normalizeText(rawText);
        String normalizedSource = normalizeText(sourceText);
        if (StringUtils.isBlank(normalizedRaw) || StringUtils.isBlank(normalizedSource)) {
            return 0d;
        }
        if (normalizedSource.contains(normalizedRaw) || normalizedRaw.contains(normalizedSource)) {
            return 1d;
        }
        int prefixLen = Math.min(32, normalizedRaw.length());
        String prefix = normalizedRaw.substring(0, prefixLen);
        if (normalizedSource.contains(prefix)) {
            return 0.7d;
        }
        return 0d;
    }

    private Integer firstInt(JSONObject item, String... keys) {
        if (item == null) {
            return null;
        }
        for (String key : keys) {
            Integer value = item.getInteger(key);
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    private String firstString(JSONObject item, String... keys) {
        if (item == null) {
            return null;
        }
        for (String key : keys) {
            String value = item.getString(key);
            if (StringUtils.isNotBlank(value)) {
                return value;
            }
        }
        return null;
    }

    private String blockKey(Integer page, Integer blockId) {
        return page + "#" + blockId;
    }

    private String normalizeChip(String chip) {
        return StringUtils.defaultString(chip).trim().toLowerCase(Locale.ROOT);
    }

    private String normalizeText(String text) {
        return StringUtils.defaultString(text).replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
    }

    private static class VerifyResult {
        private final boolean matched;
        private final double score;
        private final String sourceText;

        private VerifyResult(boolean matched, double score, String sourceText) {
            this.matched = matched;
            this.score = score;
            this.sourceText = sourceText;
        }
    }

    public static class TraceVerifySummary {
        private final Byte verifyStatus;
        private final BigDecimal confidence;

        public TraceVerifySummary(Byte verifyStatus, BigDecimal confidence) {
            this.verifyStatus = verifyStatus;
            this.confidence = confidence;
        }

        public Byte getVerifyStatus() {
            return verifyStatus;
        }

        public BigDecimal getConfidence() {
            return confidence;
        }
    }
}
