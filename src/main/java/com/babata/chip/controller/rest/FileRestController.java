package com.babata.chip.controller.rest;

import com.babata.chip.common.response.BaseResponse;
import com.babata.chip.common.response.EditorMDResponse;
import com.babata.chip.config.AlbumFileAllowedTypeConfig;
import com.babata.chip.service.PdfParseCacheService;
import com.babata.chip.util.FileUtil;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import net.coobird.thumbnailator.Thumbnails;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;

import static com.babata.chip.util.ResponseUtil.*;

@RestController
public class FileRestController {

    @Value("${files.path.pdf-file-path}")
    private String PDF_FILE_PATH;

    @Value("${files.path.album-raw-path}")
    private String ALBUM_RAW_FILE_PATH;

    @Value("${files.path.album-compress-path}")
    private String ALBUM_COMPRESS_FILE_PATH;

    @Value("${files.path.avatar-file-path}")
    private String AVATAR_FILE_PATH;

    @Resource
    private AlbumFileAllowedTypeConfig albumFileAllowedTypeConfig;

    @Resource
    private PdfParseCacheService pdfParseCacheService;

    @Resource(name = "pdfWarmupExecutor")
    private java.util.concurrent.Executor pdfWarmupExecutor;

    @PostMapping("/api/chip/pdf/upload")
    public BaseResponse uploadPdfFile(@RequestParam("file") MultipartFile[] files) throws IOException {
        List<Map<String, Object>> uploaded = new ArrayList<>();
        for (MultipartFile file : files) {
            if (file.isEmpty()) {
                return buildErrorResponse("文件为空");
            }
            String fileType = FileUtil.getFileType(Objects.requireNonNull(file.getOriginalFilename()));
            if (!Objects.equals(fileType, "pdf")) {
                return buildErrorResponse("文件格式不合法");
            }

            String fileName = file.getOriginalFilename();
            File dir = new File(System.getProperty("user.dir") + PDF_FILE_PATH);
            if (!dir.exists()) {
                dir.mkdirs();
            }
            File f = new File(dir, fileName);
            long saveStartedAt = System.nanoTime();
            file.transferTo(f);
            long serverSaveMs = java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - saveStartedAt);
            warmupParseRevisionAsync(fileName);

            Map<String, Object> item = new HashMap<>();
            item.put("fileName", fileName);
            item.put("parseStatus", "parsing");
            item.put("size", file.getSize());
            item.put("serverSaveMs", serverSaveMs);
            uploaded.add(item);
        }
        return buildSuccessResponse(uploaded);
    }

    @GetMapping("/api/chip/pdf/parse-status")
    public BaseResponse parseStatus(@RequestParam("fileName") String fileName) {
        // 返回 Source 的结构化 Parse Revision 状态。
        return buildSuccessResponse(pdfParseCacheService.getStatus(fileName));
    }

    @GetMapping("/api/chip/pdf/markdown")
    public BaseResponse getMarkdown(@RequestParam("fileName") String fileName) {
        try {
            Map<String, Object> status = pdfParseCacheService.getStatus(fileName);
            String parseStatus = String.valueOf(status.getOrDefault("parseStatus", "missing"));
            if (!"ready".equals(parseStatus)) {
                Map<String, Object> body = new HashMap<>();
                body.put("fileName", fileName);
                body.put("parseStatus", parseStatus);
                body.put("markdown", null);
                return buildErrorResponse("Markdown 尚未就绪（" + parseStatus + "）");
            }
            String markdown = pdfParseCacheService.getMarkdown(fileName);
            if (markdown == null || markdown.isBlank()) {
                return buildErrorResponse("Markdown 内容为空");
            }
            Map<String, Object> body = new HashMap<>();
            body.put("fileName", fileName);
            body.put("parseStatus", "ready");
            body.put("markdown", markdown);
            return buildSuccessResponse(body);
        } catch (Exception e) {
            return buildErrorResponse("读取 Markdown 失败: " + e.getMessage());
        }
    }

    /** 上传 Source 后异步预热 PyMuPDF4LLM Parse Revision，避免首次分析请求等待。 */
    private void warmupParseRevisionAsync(String fileName) {
        // 服务器内存较小，专用线程池限制为单并发；PDFBox 仅在 Parse Revision 失败时按需降级执行。
        java.util.concurrent.CompletableFuture.runAsync(() -> {
            try {
                pdfParseCacheService.getOrParse(fileName, null);
            } catch (Exception e) {
                // 预热失败不影响上传结果，analyze 时会降级纯文本
                org.slf4j.LoggerFactory.getLogger(FileRestController.class)
                        .warn("PyMuPDF4LLM Parse Revision warmup failed, sourceName={}: {}", fileName, e.getMessage());
            }
        }, pdfWarmupExecutor);
    }

    @PostMapping("/api/file/album")
    public EditorMDResponse uploadEditorMdAlbum(@RequestParam("editormd-image-file") MultipartFile file) throws IOException {
        if (file.isEmpty()) {
            return buildEditorMDResponse(0, "文件为空", "");
        }

        String originalFilename = file.getOriginalFilename();
        if (originalFilename == null || originalFilename.trim().isEmpty()) {
            return buildEditorMDResponse(0, "文件名不能为空", "");
        }

        String fileType = FileUtil.getFileType(originalFilename);
        if (!albumFileAllowedTypeConfig.isAllowedType(fileType)) {
            return buildEditorMDResponse(0, "文件类型非法", "");
        }

        try {
            // 确保目录存在
            File rawDir = new File(System.getProperty("user.dir") + ALBUM_RAW_FILE_PATH);
            File compressDir = new File(System.getProperty("user.dir") + ALBUM_COMPRESS_FILE_PATH);
            if (!rawDir.exists()) {
                rawDir.mkdirs();
            }
            if (!compressDir.exists()) {
                compressDir.mkdirs();
            }

            // 保存原始文件
            File rawFile = new File(rawDir, originalFilename);
            file.transferTo(rawFile);

            // 保存压缩文件
            File compressFile = new File(compressDir, originalFilename);
            try {
                Thumbnails.of(rawFile)
                        .outputQuality(0.6)
                        .scale(1.0)
                        .toFile(compressFile);
            } catch (Exception e) {
                // 如果压缩失败，至少返回原始文件
                return buildEditorMDResponse(1, "文件上传成功（压缩失败）", "/files/album/raw/" + originalFilename);
            }

            return buildEditorMDResponse(1, "文件上传成功", "/files/album/" + originalFilename);
        } catch (Exception e) {
            return buildEditorMDResponse(0, "文件上传失败: " + e.getMessage(), "");
        }
    }

    /**
     * 处理相册文件访问请求
     * 支持访问压缩图片: /files/album/图片名.jpg
     * 支持访问原始图片: /files/album/raw/图片名.jpg
     */
    @GetMapping("/files/album/{filename:.+}")
    public ResponseEntity<org.springframework.core.io.Resource> getAlbumFile(@PathVariable String filename, HttpServletRequest request) {
        // 默认返回压缩图片
        return getFileResource(filename, ALBUM_COMPRESS_FILE_PATH, request);
    }

    @GetMapping("/files/album/raw/{filename:.+}")
    public ResponseEntity<org.springframework.core.io.Resource> getAlbumRawFile(@PathVariable String filename, HttpServletRequest request) {
        // 返回原始图片
        return getFileResource(filename, ALBUM_RAW_FILE_PATH, request);
    }

    @GetMapping("/files/avatar/{filename:.+}")
    public ResponseEntity<org.springframework.core.io.Resource> getAvatarFile(@PathVariable String filename, HttpServletRequest request) {
        return getFileResource(filename, AVATAR_FILE_PATH, request);
    }

    @GetMapping("/files/pdf/{filename:.+}")
    public ResponseEntity<org.springframework.core.io.Resource> getPdfFile(@PathVariable String filename, HttpServletRequest request) {
        return getFileResource(filename, PDF_FILE_PATH, request);
    }

    /**
     * 获取文件资源的通用方法
     */
    private ResponseEntity<org.springframework.core.io.Resource> getFileResource(String filename, String filePath, HttpServletRequest request) {
        // 构建文件路径
        String fullPath = System.getProperty("user.dir") + filePath + filename;
        File file = new File(fullPath);

        // 检查文件是否存在
        if (!file.exists() || !file.isFile()) {
            return ResponseEntity.notFound().build();
        }

        // 创建文件资源
        org.springframework.core.io.Resource resource = new FileSystemResource(file);

        // 获取文件内容类型
        String contentType = request.getServletContext().getMimeType(file.getAbsolutePath());
        if (contentType == null) {
            contentType = "application/octet-stream";
        }

        // 设置响应头
        HttpHeaders headers = new HttpHeaders();
        headers.add(HttpHeaders.CONTENT_DISPOSITION, "inline; filename*=UTF-8''" + java.net.URLEncoder.encode(filename, StandardCharsets.UTF_8));

        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(contentType))
                .headers(headers)
                .body(resource);
    }
}
