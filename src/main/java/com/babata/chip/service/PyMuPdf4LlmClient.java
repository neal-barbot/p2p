package com.babata.chip.service;

import com.babata.chip.common.dto.PdfParsedContentDTO;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.SeekableByteChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.StandardOpenOption;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/** 本地 PyMuPDF4LLM 适配器；Python 入口明确关闭 OCR。 */
@Service
public class PyMuPdf4LlmClient {
    private static final int MAX_LOG_BYTES = 8192;

    @Value("${pymupdf4llm.python:/home/chip/.venv-pymupdf4llm/bin/python}")
    private String pythonCommand;

    @Value("${pymupdf4llm.script:/home/chip/pymupdf4llm_to_markdown.py}")
    private String scriptPath;

    @Value("${pymupdf4llm.timeout-seconds:120}")
    private long timeoutSeconds;

    @Value("${pymupdf4llm.quality.min-text-chars:80}")
    private int minTextChars;

    @Value("${pymupdf4llm.quality.max-garble-ratio:0.05}")
    private double maxGarbleRatio;

    public PdfParsedContentDTO parseByLocalFile(Path localFile) throws Exception {
        if (localFile == null || !Files.isRegularFile(localFile)) {
            throw new IllegalArgumentException("local pdf missing: " + localFile);
        }
        if (StringUtils.isBlank(pythonCommand) || StringUtils.isBlank(scriptPath)) {
            throw new IllegalStateException("pymupdf4llm.python or pymupdf4llm.script is empty");
        }
        Path script = Path.of(scriptPath);
        if (!Files.isRegularFile(script)) {
            throw new IllegalStateException("pymupdf4llm script missing: " + script);
        }

        Path markdownOutput = Files.createTempFile("pymupdf4llm-", ".md");
        Path parseRevisionOutput = Files.createTempFile("pymupdf4llm-", ".json");
        Path log = Files.createTempFile("pymupdf4llm-", ".log");
        Process process = null;
        try {
            process = new ProcessBuilder(List.of(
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
                boolean terminated = terminateProcessTree(process);
                if (!terminated) {
                    throw new IllegalStateException(
                            "pymupdf4llm timed out and its process tree could not be terminated");
                }
                throw new IllegalStateException(
                        "pymupdf4llm timed out after " + timeout.getSeconds() + " seconds");
            }
            if (process.exitValue() != 0) {
                String detail = readLogTail(log);
                throw new IllegalStateException(
                        "pymupdf4llm failed (exit=" + process.exitValue() + "): "
                                + tail(detail, 500));
            }

            String markdown = Files.readString(markdownOutput, StandardCharsets.UTF_8);
            String parseRevisionJson = Files.readString(parseRevisionOutput, StandardCharsets.UTF_8);
            if (StringUtils.isBlank(markdown)) {
                throw new IllegalStateException("pymupdf4llm produced empty Markdown");
            }
            validateParseRevision(parseRevisionJson);

            PdfParsedContentDTO dto = new PdfParsedContentDTO();
            dto.setMarkdownWithAnchors(markdown);
            dto.setContentListJson(parseRevisionJson);
            return dto;
        } catch (IOException e) {
            throw new IllegalStateException(
                    "Unable to start PyMuPDF4LLM Python command '" + pythonCommand + "'", e);
        } finally {
            if (process == null || !process.isAlive()) {
                Files.deleteIfExists(markdownOutput);
                Files.deleteIfExists(parseRevisionOutput);
                Files.deleteIfExists(log);
            }
        }
    }

    private static boolean terminateProcessTree(Process process) throws InterruptedException {
        List<ProcessHandle> handles = new ArrayList<>(process.descendants().toList());
        handles.sort(Comparator.comparingLong(ProcessHandle::pid).reversed());
        for (ProcessHandle handle : handles) {
            handle.destroyForcibly();
        }
        process.destroyForcibly();

        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            boolean descendantAlive = handles.stream().anyMatch(ProcessHandle::isAlive);
            if (!process.isAlive() && !descendantAlive) {
                return true;
            }
            Thread.sleep(25);
        }
        return !process.isAlive() && handles.stream().noneMatch(ProcessHandle::isAlive);
    }

    private static String readLogTail(Path log) throws IOException {
        long fileSize = Files.size(log);
        int bytesToRead = (int) Math.min(fileSize, MAX_LOG_BYTES);
        ByteBuffer buffer = ByteBuffer.allocate(bytesToRead);
        try (SeekableByteChannel channel = Files.newByteChannel(log, StandardOpenOption.READ)) {
            channel.position(Math.max(0, fileSize - bytesToRead));
            while (buffer.hasRemaining() && channel.read(buffer) >= 0) {
                // 持续读取，直到填满限定大小的缓冲区或到达文件末尾。
            }
        }
        return new String(buffer.array(), 0, buffer.position(), StandardCharsets.UTF_8).trim();
    }

    private static String tail(String value, int maxLength) {
        if (value.length() <= maxLength) {
            return value;
        }
        return "..." + value.substring(value.length() - maxLength + 3);
    }

    static void validateParseRevision(String parseRevisionJson) {
        PdfParseRevisionValidator.validate(parseRevisionJson, Set.of("pymupdf4llm"));
    }
}
