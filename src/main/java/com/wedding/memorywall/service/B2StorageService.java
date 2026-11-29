package com.wedding.memorywall.service;

import com.wedding.memorywall.config.B2Properties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.io.IOException;
import java.util.UUID;

@Service
@ConditionalOnProperty(name = "app.storage.provider", havingValue = "b2", matchIfMissing = true)
public class B2StorageService implements ImageStorageService {

    private static final Logger log = LoggerFactory.getLogger(B2StorageService.class);
    private static final String KEY_PREFIX = "wishes/";

    @Nullable
    private final S3Client s3Client;
    private final B2Properties properties;

    public B2StorageService(ObjectProvider<S3Client> s3ClientProvider, B2Properties properties) {
        this.s3Client = s3ClientProvider.getIfAvailable();
        this.properties = properties;
        if (this.s3Client == null) {
            log.warn("Backblaze B2 credentials (B2_KEY_ID / B2_APP_KEY) are not set. Text wishes will work; set B2 keys or STORAGE_PROVIDER=gdrive for photo uploads.");
        }
    }

    @Override
    public String uploadImage(MultipartFile file) {
        ensureConfigured();
        ImageValidationSupport.ResolvedFileType fileType = ImageValidationSupport.validateAndResolve(file);
        String key = KEY_PREFIX + UUID.randomUUID() + fileType.extension();

        try {
            byte[] bytes = file.getBytes();
            PutObjectRequest putRequest = PutObjectRequest.builder()
                    .bucket(properties.getBucketName().trim())
                    .key(key)
                    .contentType(fileType.contentType())
                    .contentLength((long) bytes.length)
                    .build();

            s3Client.putObject(putRequest, RequestBody.fromBytes(bytes));
            return buildPublicUrl(key);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to read uploaded image.", ex);
        }
    }

    @Override
    public void deleteImageByUrl(String imageUrl) {
        if (imageUrl == null || imageUrl.isBlank()) {
            return;
        }
        if (!isConfigured()) {
            log.warn("Skipping B2 cleanup because Backblaze B2 credentials are not configured.");
            return;
        }

        int prefixIndex = imageUrl.indexOf(KEY_PREFIX);
        if (prefixIndex < 0) {
            log.debug("Skipping B2 cleanup for non-B2 image URL: {}", imageUrl);
            return;
        }

        String key = imageUrl.substring(prefixIndex);
        try {
            DeleteObjectRequest deleteRequest = DeleteObjectRequest.builder()
                    .bucket(properties.getBucketName().trim())
                    .key(key)
                    .build();
            s3Client.deleteObject(deleteRequest);
        } catch (Exception ex) {
            log.warn("Failed to delete B2 object '{}': {}", key, ex.getMessage());
        }
    }

    private String buildPublicUrl(String key) {
        String customBase = properties.getPublicUrlBase();
        if (customBase != null && !customBase.isBlank()) {
            return stripTrailingSlashes(normalizeHttps(customBase.trim())) + "/" + key;
        }
        String endpoint = stripTrailingSlashes(normalizeHttps(properties.getEndpoint().trim()));
        String bucket = properties.getBucketName().trim();
        return endpoint + "/" + bucket + "/" + key;
    }

    private static String normalizeHttps(String url) {
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            return "https://" + url;
        }
        return url;
    }

    private void ensureConfigured() {
        if (!isConfigured()) {
            throw new IllegalStateException("Backblaze B2 storage is not configured. Check B2_KEY_ID, B2_APP_KEY, and B2_BUCKET_NAME.");
        }
    }

    private boolean isConfigured() {
        return s3Client != null
                && isNotBlank(properties.getKeyId())
                && isNotBlank(properties.getAppKey())
                && isNotBlank(properties.getBucketName());
    }

    private static boolean isNotBlank(String value) {
        return value != null && !value.isBlank();
    }

    private static String stripTrailingSlashes(String value) {
        int end = value.length();
        while (end > 0 && value.charAt(end - 1) == '/') {
            end--;
        }
        return value.substring(0, end);
    }
}
