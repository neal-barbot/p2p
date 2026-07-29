package com.babata.chip.service;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import org.apache.commons.lang3.StringUtils;

import java.util.Set;

final class PdfParseRevisionValidator {
    static final String CURRENT_ENGINE = "pymupdf4llm";
    static final String LEGACY_ENGINE = "docling";
    static final Set<String> SUPPORTED_ENGINES = Set.of(CURRENT_ENGINE, LEGACY_ENGINE);

    private PdfParseRevisionValidator() {
    }

    static void validate(String parseRevisionJson, Set<String> allowedEngines) {
        JSONArray blocks;
        try {
            blocks = JSON.parseArray(parseRevisionJson);
        } catch (Exception e) {
            throw new IllegalStateException("parser produced invalid content list JSON", e);
        }
        if (blocks == null || blocks.size() < 2) {
            throw new IllegalStateException("parser produced no evidence blocks");
        }
        JSONObject metadata = blocks.getJSONObject(0);
        if (metadata == null
                || !"metadata".equals(metadata.getString("type"))
                || !allowedEngines.contains(metadata.getString("engine"))
                || !Integer.valueOf(1).equals(metadata.getInteger("version"))
                || !(metadata.get("ocr_used") instanceof Boolean)) {
            throw new IllegalStateException("Parse Revision metadata is missing or unsupported");
        }
        for (int i = 1; i < blocks.size(); i++) {
            JSONObject block = blocks.getJSONObject(i);
            boolean valid = block != null
                    && StringUtils.isNotBlank(block.getString("type"))
                    && Integer.valueOf(i - 1).equals(block.getInteger("block_id"))
                    && block.getInteger("page") != null
                    && block.getInteger("page") >= 1
                    && isFiniteBoundingBox(block.getJSONArray("bbox"))
                    && StringUtils.isNotBlank(block.getString("self_ref"))
                    && StringUtils.isNotBlank(block.getString("text"));
            if (valid && "table".equals(block.getString("type"))) {
                valid = StringUtils.isNotBlank(block.getString("table_body"));
            }
            if (!valid) {
                throw new IllegalStateException(
                        "Parse Revision contains invalid evidence block at index " + i);
            }
        }
    }

    static String engineOf(String parseRevisionJson) {
        JSONArray blocks = JSON.parseArray(parseRevisionJson);
        JSONObject metadata = blocks == null || blocks.isEmpty() ? null : blocks.getJSONObject(0);
        String engine = metadata == null ? null : metadata.getString("engine");
        if (!SUPPORTED_ENGINES.contains(engine)) {
            throw new IllegalStateException("Parse Revision engine is missing or unsupported");
        }
        return engine;
    }

    static boolean isSupportedRevisionId(String revisionId) {
        return StringUtils.startsWithAny(
                revisionId, CURRENT_ENGINE + ":", LEGACY_ENGINE + ":");
    }

    private static boolean isFiniteBoundingBox(JSONArray bbox) {
        if (bbox == null || bbox.size() != 4) {
            return false;
        }
        for (int i = 0; i < bbox.size(); i++) {
            Object coordinate = bbox.get(i);
            if (!(coordinate instanceof Number number) || !Double.isFinite(number.doubleValue())) {
                return false;
            }
        }
        return true;
    }
}
