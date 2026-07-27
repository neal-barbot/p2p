package com.babata.chip.util;

import java.io.FileInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 文件内容 MD5 工具（PdfParseCacheService / PdfTextCacheService / compare 缓存 key 共用）。
 *
 * <p>带 (size, mtime) 校验的内存缓存：parse-status 轮询每 3s 会对每个 PDF 求两次 MD5，
 * 大 datasheet 下这是纯粹的重复全文件 IO；文件大小或修改时间一变即失效，语义与直接计算一致。
 */
public final class FileMd5Util {

    private static final ConcurrentHashMap<String, CacheEntry> CACHE = new ConcurrentHashMap<>();
    private static final int CACHE_MAX_ENTRIES = 512;

    private record CacheEntry(long size, long modifiedMs, String md5) {
    }

    private FileMd5Util() {
    }

    public static String md5Hex(String filePath) throws IOException {
        long size = -1L;
        long modifiedMs = -1L;
        try {
            BasicFileAttributes attrs = Files.readAttributes(Path.of(filePath), BasicFileAttributes.class);
            size = attrs.size();
            modifiedMs = attrs.lastModifiedTime().toMillis();
        } catch (IOException | RuntimeException ignored) {
            // 读不到属性就退化为每次实算
        }
        if (size >= 0) {
            CacheEntry hit = CACHE.get(filePath);
            if (hit != null && hit.size() == size && hit.modifiedMs() == modifiedMs) {
                return hit.md5();
            }
        }
        String md5 = compute(filePath);
        if (size >= 0) {
            if (CACHE.size() >= CACHE_MAX_ENTRIES) {
                CACHE.clear();
            }
            CACHE.put(filePath, new CacheEntry(size, modifiedMs, md5));
        }
        return md5;
    }

    private static String compute(String filePath) throws IOException {
        try (FileInputStream fis = new FileInputStream(filePath)) {
            MessageDigest md = newMessageDigest();
            byte[] buffer = new byte[8192];
            int read;
            while ((read = fis.read(buffer)) != -1) {
                md.update(buffer, 0, read);
            }
            return toHex(md.digest());
        }
    }

    public static String md5Hex(byte[] data) {
        MessageDigest md = newMessageDigest();
        md.update(data);
        return toHex(md.digest());
    }

    private static MessageDigest newMessageDigest() {
        try {
            return MessageDigest.getInstance("MD5");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("MD5 algorithm not found", e);
        }
    }

    private static String toHex(byte[] digest) {
        StringBuilder sb = new StringBuilder();
        for (byte b : digest) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }
}
