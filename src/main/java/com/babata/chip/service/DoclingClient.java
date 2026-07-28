package com.babata.chip.service;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.babata.chip.common.dto.PdfParsedContentDTO;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Docling 本地 Python 适配器。 */
@Service
public class DoclingClient {

    @Value("${docling.python:/home/chip/.venv-docling/bin/python}")
    private String pythonCommand;

    @Value("${docling.script:/home/chip/docling_to_markdown.py}")
    private String scriptPath;

    @Value("${docling.timeout-seconds:300}")
    private long timeoutSeconds;

    @Value("${docling.quality.min-text-chars:80}")
    private int minTextChars;

    @Value("${docling.quality.max-garble-ratio:0.05}")
    private double maxGarbleRatio;

    public PdfParsedContentDTO parseByLocalFile(Path localFile) throws Exception {
        if (localFile == null || !Files.isRegularFile(localFile)) {
            throw new IllegalArgumentException("local pdf missing: " + localFile);
        }
        if (StringUtils.isBlank(pythonCommand) || StringUtils.isBlank(scriptPath)) {
            throw new IllegalStateException("docling.python or docling.script is empty");
        }
        Path script = Path.of(scriptPath);
        if (!Files.isRegularFile(script)) {
            throw new IllegalStateException("docling script missing: " + script);
        }

        Path markdownOutput = Files.createTempFile("docling-", ".md");
        Path parseRevisionOutput = Files.createTempFile("docling-", ".json");
        Path log = Files.createTempFile("docling-", ".log");
        try {
            Process process = new ProcessBuilder(List.of(
                    pythonCommand, script.toAbsolutePath().toString(),
                    "--input", localFile.toAbsolutePath().toString(),
                    "--output", markdownOutput.toString(),
                    "--parse-revision-output", parseRevisionOutput.toString(),
                    "--min-text-chars", String.valueOf(Math.max(0, minTextChars)),
                    "--max-garble-ratio", String.valueOf(Math.max(0, maxGarbleRatio))))
                    .redirectErrorStream(true)
                    .redirectOutput(log.toFile())
                    .start();
            Duration timeout = Duration.ofSeconds(Math.max(1, timeoutSeconds));
            if (!process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
                process.destroyForcibly();
                process.waitFor(5, TimeUnit.SECONDS);
                throw new IllegalStateException("docling timed out after " + timeout.getSeconds() + " seconds");
            }
            if (process.exitValue() != 0) {
                String detail = Files.readString(log, StandardCharsets.UTF_8).trim();
                throw new IllegalStateException("docling failed (exit=" + process.exitValue() + "): "
                        + StringUtils.abbreviate(detail, 500));
            }

            String markdown = Files.readString(markdownOutput, StandardCharsets.UTF_8);
            String parseRevisionJson = Files.readString(parseRevisionOutput, StandardCharsets.UTF_8);
            if (StringUtils.isBlank(markdown)) {
                throw new IllegalStateException("docling produced empty Markdown");
            }
            validateParseRevision(parseRevisionJson);

            PdfParsedContentDTO dto = new PdfParsedContentDTO();
            dto.setMarkdownWithAnchors(markdown);
            // DTO/数据库字段沿用 contentListJson 名称以保持现有存储契约。
            dto.setContentListJson(parseRevisionJson);
            return dto;
        } catch (IOException e) {
            throw new IllegalStateException("Unable to start Docling Python command '" + pythonCommand + "'", e);
        } finally {
            Files.deleteIfExists(markdownOutput);
            Files.deleteIfExists(parseRevisionOutput);
            Files.deleteIfExists(log);
        }
    }

    static void validateParseRevision(String parseRevisionJson) {
        JSONArray blocks;
        try {
            blocks = JSON.parseArray(parseRevisionJson);
        } catch (Exception e) {
            throw new IllegalStateException("docling produced invalid content list JSON", e);
        }
        if (blocks == null || blocks.size() < 2) {
            throw new IllegalStateException("docling produced no evidence blocks");
        }
        JSONObject metadata = blocks.getJSONObject(0);
        if (metadata == null
                || !"metadata".equals(metadata.getString("type"))
                || !"docling".equals(metadata.getString("engine"))
                || !Integer.valueOf(1).equals(metadata.getInteger("version"))
                || !(metadata.get("ocr_used") instanceof Boolean)) {
            throw new IllegalStateException("Docling Parse Revision metadata is missing or unsupported");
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
                throw new IllegalStateException("Docling Parse Revision contains invalid evidence block at index " + i);
            }
        }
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
