package com.babata.chip.service;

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

/** pdfplumber 本地 Python 适配器。 */
@Service
public class PdfplumberClient {

    /** 用于区分历史 MinerU/LiteParse 缓存，避免同 MD5 文件复用旧解析结果。 */
    public static final String CACHE_MARKER = "{\"engine\":\"pdfplumber\",\"version\":1}";

    @Value("${pdfplumber.python:/home/chip/.venv-pdfplumber/bin/python}")
    private String pythonCommand;

    @Value("${pdfplumber.script:/home/chip/pdfplumber_to_markdown.py}")
    private String scriptPath;

    @Value("${pdfplumber.timeout-seconds:120}")
    private long timeoutSeconds;

    public PdfParsedContentDTO parseByLocalFile(Path localFile) throws Exception {
        if (localFile == null || !Files.isRegularFile(localFile)) {
            throw new IllegalArgumentException("local pdf missing: " + localFile);
        }
        if (StringUtils.isBlank(pythonCommand) || StringUtils.isBlank(scriptPath)) {
            throw new IllegalStateException("pdfplumber.python or pdfplumber.script is empty");
        }
        Path script = Path.of(scriptPath);
        if (!Files.isRegularFile(script)) {
            throw new IllegalStateException("pdfplumber script missing: " + script);
        }

        Path output = Files.createTempFile("pdfplumber-", ".md");
        Path log = Files.createTempFile("pdfplumber-", ".log");
        try {
            Process process = new ProcessBuilder(List.of(
                    pythonCommand, script.toAbsolutePath().toString(),
                    "--input", localFile.toAbsolutePath().toString(),
                    "--output", output.toString()))
                    .redirectErrorStream(true)
                    .redirectOutput(log.toFile())
                    .start();
            Duration timeout = Duration.ofSeconds(Math.max(1, timeoutSeconds));
            if (!process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
                process.destroyForcibly();
                process.waitFor(5, TimeUnit.SECONDS);
                throw new IllegalStateException("pdfplumber timed out after " + timeout.getSeconds() + " seconds");
            }
            if (process.exitValue() != 0) {
                String detail = Files.readString(log, StandardCharsets.UTF_8).trim();
                throw new IllegalStateException("pdfplumber failed (exit=" + process.exitValue() + "): "
                        + StringUtils.abbreviate(detail, 500));
            }
            String markdown = Files.readString(output, StandardCharsets.UTF_8);
            if (StringUtils.isBlank(markdown)) {
                throw new IllegalStateException("pdfplumber produced empty text");
            }
            PdfParsedContentDTO dto = new PdfParsedContentDTO();
            dto.setMarkdownWithAnchors(markdown);
            dto.setContentListJson(CACHE_MARKER);
            return dto;
        } catch (IOException e) {
            throw new IllegalStateException("Unable to start pdfplumber Python command '" + pythonCommand + "'", e);
        } finally {
            Files.deleteIfExists(output);
            Files.deleteIfExists(log);
        }
    }
}
