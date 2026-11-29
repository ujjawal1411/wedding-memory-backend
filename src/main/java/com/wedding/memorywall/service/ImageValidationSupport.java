package com.wedding.memorywall.service;

import org.springframework.web.multipart.MultipartFile;

import java.util.Locale;
import java.util.Map;

final class ImageValidationSupport {

    static final long MAX_FILE_SIZE_BYTES = 5L * 1024L * 1024L;

    private static final Map<String, String> CONTENT_TYPE_TO_EXT = Map.of(
            "image/jpeg", ".jpg",
            "image/jpg", ".jpg",
            "image/png", ".png",
            "image/webp", ".webp",
            "image/gif", ".gif",
            "image/heic", ".heic",
            "image/heif", ".heif"
    );

    private static final Map<String, String> EXT_TO_CONTENT_TYPE = Map.of(
            ".jpg", "image/jpeg",
            ".jpeg", "image/jpeg",
            ".png", "image/png",
            ".webp", "image/webp",
            ".gif", "image/gif",
            ".heic", "image/heic",
            ".heif", "image/heif"
    );

    private ImageValidationSupport() {
    }

    static ResolvedFileType validateAndResolve(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Uploaded photo cannot be empty.");
        }
        if (file.getSize() > MAX_FILE_SIZE_BYTES) {
            throw new IllegalArgumentException("Image size must not exceed 5 MB.");
        }

        String contentType = file.getContentType();
        if (contentType != null) {
            String normalized = contentType.toLowerCase(Locale.ROOT).split(";")[0].trim();
            String ext = CONTENT_TYPE_TO_EXT.get(normalized);
            if (ext != null) {
                return new ResolvedFileType(normalized.equals("image/jpg") ? "image/jpeg" : normalized, ext);
            }
        }

        String originalName = file.getOriginalFilename();
        if (originalName != null) {
            String lower = originalName.toLowerCase(Locale.ROOT);
            for (Map.Entry<String, String> entry : EXT_TO_CONTENT_TYPE.entrySet()) {
                if (lower.endsWith(entry.getKey())) {
                    String canonicalExt = entry.getKey().equals(".jpeg") ? ".jpg" : entry.getKey();
                    return new ResolvedFileType(entry.getValue(), canonicalExt);
                }
            }
        }

        throw new IllegalArgumentException("Unsupported file type. Please upload JPG, PNG, WEBP, GIF, or HEIC images.");
    }

    record ResolvedFileType(String contentType, String extension) {
    }
}
