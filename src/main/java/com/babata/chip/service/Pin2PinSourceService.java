package com.babata.chip.service;

import com.babata.chip.common.request.Pin2PinSourceRef;
import com.babata.chip.common.response.Pin2PinWorkspaceSnapshot;
import com.babata.chip.repository.Pin2PinSourceRepository;
import com.babata.chip.repository.model.Pin2PinSourceRecord;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

@Service
public class Pin2PinSourceService {
    private final Pin2PinSourceRepository sourceRepository;
    private final Pin2PinWorkspaceService workspaceService;
    private final PdfParseCacheService pdfParseCacheService;
    private final PdfTextCacheService pdfTextCacheService;
    private final Executor pdfWarmupExecutor;

    @Value("${files.path.pdf-file-path:/files/pdf/}")
    private String pdfFilePath;

    @Value("${chip.pin2pin.source-max-bytes:67108864}")
    private long sourceMaxBytes;

    public Pin2PinSourceService(
            Pin2PinSourceRepository sourceRepository,
            Pin2PinWorkspaceService workspaceService,
            PdfParseCacheService pdfParseCacheService,
            PdfTextCacheService pdfTextCacheService,
            @Qualifier("pdfWarmupExecutor") Executor pdfWarmupExecutor
    ) {
        this.sourceRepository = sourceRepository;
        this.workspaceService = workspaceService;
        this.pdfParseCacheService = pdfParseCacheService;
        this.pdfTextCacheService = pdfTextCacheService;
        this.pdfWarmupExecutor = pdfWarmupExecutor;
    }

    public Pin2PinWorkspaceSnapshot.Source upload(
            String workspaceId,
            Integer userId,
            MultipartFile file,
            String chipPartNumber
    ) throws IOException {
        workspaceService.requireAuthorizedSession(workspaceId, userId);
        validatePdf(file);

        String sourceId = "src_" + UUID.randomUUID().toString().replace("-", "");
        String storageKey = userId + "/" + sourceId + ".pdf";
        Path target = resolveStoragePath(storageKey);
        Files.createDirectories(target.getParent());
        try (InputStream input = file.getInputStream()) {
            Files.copy(input, target, StandardCopyOption.REPLACE_EXISTING);
        }

        Pin2PinSourceRecord source;
        try {
            source = new Pin2PinSourceRecord();
            source.setId(sourceId);
            source.setWorkspaceId(workspaceId);
            source.setUserId(Long.valueOf(userId));
            source.setOriginalFileName(Objects.requireNonNull(file.getOriginalFilename()));
            source.setStorageKey(storageKey);
            source.setFileMd5(pdfParseCacheService.getFileMd5(storageKey));
            source.setChipPartNumber(StringUtils.defaultIfBlank(
                    chipPartNumber,
                    stripPdfSuffix(file.getOriginalFilename())
            ));
            source.setSizeBytes(file.getSize());
            source.setStatus("parsing");
            source.setEvidenceUsable(false);
            sourceRepository.insert(source);
        } catch (IOException | RuntimeException persistenceError) {
            deleteQuietly(target);
            throw persistenceError;
        }

        CompletableFuture.runAsync(() -> parseSource(source), pdfWarmupExecutor);
        return toSnapshot(source);
    }

    public List<Pin2PinWorkspaceSnapshot.Source> listAuthorized(String workspaceId, Integer userId) {
        return sourceRepository.listAuthorized(workspaceId, userId).stream()
                .map(this::toSnapshot)
                .toList();
    }

    public Pin2PinWorkspaceSnapshot.Source retry(String workspaceId, Integer userId, String sourceId) {
        workspaceService.requireAuthorizedSession(workspaceId, userId);
        Pin2PinSourceRecord source = requireAuthorizedSource(workspaceId, userId, sourceId);
        if (!"failed".equals(source.getStatus()) && !"degraded".equals(source.getStatus())) {
            throw new SourceStateException("source_retry_not_allowed");
        }
        source.setStatus("parsing");
        source.setParseRevisionId(null);
        source.setEvidenceUsable(false);
        source.setWarningCode(null);
        source.setErrorCode(null);
        sourceRepository.updateParseState(source);
        CompletableFuture.runAsync(() -> parseSource(source), pdfWarmupExecutor);
        return toSnapshot(source);
    }

    public void delete(String workspaceId, Integer userId, String sourceId) {
        workspaceService.requireAuthorizedSession(workspaceId, userId);
        Pin2PinSourceRecord source = requireAuthorizedSource(workspaceId, userId, sourceId);
        if (!sourceRepository.deleteAuthorized(sourceId, workspaceId, userId)) {
            throw new SourceForbiddenException();
        }
        if (StringUtils.isNotBlank(source.getStorageKey())) {
            deleteQuietly(resolveStoragePath(source.getStorageKey()));
        }
    }

    public List<ResolvedSource> resolveUsableSources(
            String workspaceId,
            Integer userId,
            List<Pin2PinSourceRef> references
    ) {
        workspaceService.requireAuthorizedSession(workspaceId, userId);
        if (references == null || references.isEmpty()) {
            return List.of();
        }
        Map<String, ResolvedSource> unique = new LinkedHashMap<>();
        for (Pin2PinSourceRef reference : references) {
            if (reference == null || StringUtils.isBlank(reference.sourceId())) {
                throw new SourceStateException("source_reference_invalid");
            }
            Pin2PinSourceRecord source = requireAuthorizedSource(workspaceId, userId, reference.sourceId());
            if (!Boolean.TRUE.equals(source.getEvidenceUsable())
                    || (!"ready".equals(source.getStatus()) && !"degraded".equals(source.getStatus()))) {
                throw new SourceStateException("source_not_usable");
            }
            if (StringUtils.isBlank(reference.parseRevisionId())
                    || !Objects.equals(reference.parseRevisionId(), source.getParseRevisionId())) {
                throw new SourceStateException("parse_revision_conflict");
            }
            unique.put(source.getId(), new ResolvedSource(
                    source.getId(),
                    source.getStorageKey(),
                    source.getChipPartNumber(),
                    source.getParseRevisionId(),
                    source.getStatus()
            ));
        }
        return new ArrayList<>(unique.values());
    }

    private void parseSource(Pin2PinSourceRecord source) {
        try {
            var revision = pdfParseCacheService.getOrParse(
                    source.getStorageKey(), source.getChipPartNumber());
            source.setStatus("ready");
            source.setParseRevisionId(
                    PdfParseRevisionValidator.engineOf(revision.getContentListJson())
                            + ":" + source.getFileMd5());
            source.setEvidenceUsable(true);
            source.setWarningCode(null);
            source.setErrorCode(null);
        } catch (Exception parserError) {
            try {
                String text = pdfTextCacheService.getOrParse(source.getStorageKey());
                if (StringUtils.isBlank(text)) {
                    throw new IllegalStateException("empty fallback text");
                }
                source.setStatus("degraded");
                source.setParseRevisionId("pdfbox:" + source.getFileMd5());
                source.setEvidenceUsable(true);
                source.setWarningCode("pymupdf4llm_failed_pdfbox_fallback");
                source.setErrorCode(null);
            } catch (Exception fallbackError) {
                source.setStatus("failed");
                source.setParseRevisionId(null);
                source.setEvidenceUsable(false);
                source.setWarningCode(null);
                source.setErrorCode("parse_failed");
            }
        }
        sourceRepository.updateParseState(source);
    }

    private Pin2PinSourceRecord requireAuthorizedSource(String workspaceId, Integer userId, String sourceId) {
        Pin2PinSourceRecord source = sourceRepository.getAuthorized(sourceId, workspaceId, userId);
        if (source == null) {
            throw new SourceForbiddenException();
        }
        return source;
    }

    private Pin2PinWorkspaceSnapshot.Source toSnapshot(Pin2PinSourceRecord source) {
        return new Pin2PinWorkspaceSnapshot.Source(
                source.getId(),
                source.getOriginalFileName(),
                source.getChipPartNumber(),
                source.getStatus(),
                source.getParseRevisionId(),
                Boolean.TRUE.equals(source.getEvidenceUsable()),
                source.getWarningCode(),
                source.getErrorCode()
        );
    }

    private void validatePdf(MultipartFile file) throws IOException {
        if (file == null || file.isEmpty() || file.getOriginalFilename() == null) {
            throw new SourceStateException("source_file_empty");
        }
        if (file.getSize() > sourceMaxBytes) {
            throw new SourceStateException("source_file_too_large");
        }
        String lower = file.getOriginalFilename().toLowerCase();
        if (!lower.endsWith(".pdf")) {
            throw new SourceStateException("source_file_type_invalid");
        }
        try (InputStream input = file.getInputStream()) {
            byte[] header = input.readNBytes(1024);
            if (!new String(header, java.nio.charset.StandardCharsets.ISO_8859_1).contains("%PDF-")) {
                throw new SourceStateException("source_file_content_invalid");
            }
        }
    }

    private Path resolveStoragePath(String storageKey) {
        Path root = Path.of(System.getProperty("user.dir") + pdfFilePath).toAbsolutePath().normalize();
        Path target = root.resolve(storageKey).normalize();
        if (!target.startsWith(root)) {
            throw new SourceStateException("source_storage_path_invalid");
        }
        return target;
    }

    private String stripPdfSuffix(String fileName) {
        return fileName.replaceFirst("(?i)\\.pdf$", "");
    }

    private void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException ignored) {
        }
    }

    public record ResolvedSource(
            String sourceId,
            String storageKey,
            String chipPartNumber,
            String parseRevisionId,
            String status
    ) {
    }

    public static final class SourceForbiddenException extends RuntimeException {
    }

    public static final class SourceStateException extends RuntimeException {
        private final String code;

        public SourceStateException(String code) {
            super(code);
            this.code = code;
        }

        public String getCode() {
            return code;
        }
    }
}
