package com.wedding.memorywall.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wedding.memorywall.config.GoogleDriveProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
@ConditionalOnProperty(name = "app.storage.provider", havingValue = "gdrive")
@EnableConfigurationProperties(GoogleDriveProperties.class)
public class GoogleDriveStorageService implements ImageStorageService {

    private static final Logger log = LoggerFactory.getLogger(GoogleDriveStorageService.class);
    private static final String TOKEN_URL = "https://oauth2.googleapis.com/token";
    private static final String UPLOAD_URL = "https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id";
    private static final String FILES_URL = "https://www.googleapis.com/drive/v3/files";
    private static final Pattern DRIVE_ID_PATTERN = Pattern.compile("[?&]id=([a-zA-Z0-9_-]+)|/d/([a-zA-Z0-9_-]+)");

    private final GoogleDriveProperties properties;
    private final ObjectMapper objectMapper;
    private final RestClient restClient;

    private String cachedAccessToken;
    private Instant tokenExpiresAt = Instant.EPOCH;

    public GoogleDriveStorageService(GoogleDriveProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.restClient = RestClient.create();
    }

    @Override
    public String uploadImage(MultipartFile file) {
        ensureConfigured();
        ImageValidationSupport.ResolvedFileType fileType = ImageValidationSupport.validateAndResolve(file);

        String fileName = "wedding-memory-" + UUID.randomUUID() + fileType.extension();
        String accessToken = getAccessToken();

        try {
            String boundary = "wedding_b_" + UUID.randomUUID().toString().replace("-", "");
            byte[] multipartBody = buildMultipartRelatedBody(boundary, fileName, fileType.contentType(), file.getBytes());

            JsonNode response = restClient.post()
                    .uri(UPLOAD_URL)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                    .header(HttpHeaders.CONTENT_TYPE, "multipart/related; boundary=" + boundary)
                    .body(multipartBody)
                    .retrieve()
                    .body(JsonNode.class);

            if (response == null || !response.hasNonNull("id")) {
                throw new IllegalStateException("Google Drive did not return a file ID.");
            }

            String fileId = response.get("id").asText();
            makeFilePubliclyViewable(fileId, accessToken);
            return "https://lh3.googleusercontent.com/d/" + fileId + "=w1200";
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to prepare image for Google Drive upload.", ex);
        }
    }

    @Override
    public void deleteImageByUrl(String imageUrl) {
        if (imageUrl == null || imageUrl.isBlank() || !isConfigured()) {
            return;
        }

        String fileId = extractFileId(imageUrl);
        if (fileId == null) {
            return;
        }

        try {
            String accessToken = getAccessToken();
            restClient.delete()
                    .uri(FILES_URL + "/" + fileId)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                    .retrieve()
                    .toBodilessEntity();
        } catch (Exception ex) {
            log.warn("Failed to delete Google Drive file '{}': {}", fileId, ex.getMessage());
        }
    }

    @Override
    public Set<String> findRemovedImageUrls(Collection<String> imageUrls) {
        if (imageUrls == null || imageUrls.isEmpty() || !isConfigured()) {
            return Set.of();
        }

        String folderId = properties.getFolderId() == null ? "" : properties.getFolderId().trim();
        if (folderId.isEmpty()) {
            return Set.of();
        }

        try {
            String accessToken = getAccessToken();
            Set<String> activeFileIds = fetchActiveFolderFileIds(folderId, accessToken);
            Set<String> removedUrls = new HashSet<>();

            for (String url : imageUrls) {
                if (url == null || url.isBlank()) {
                    continue;
                }
                String fileId = extractFileId(url);
                if (fileId == null || activeFileIds.contains(fileId)) {
                    continue;
                }
                // Double-check individual file status before confirming deletion from the wall
                if (isFileTrashedOrDeleted(fileId, accessToken)) {
                    removedUrls.add(url);
                }
            }
            return removedUrls;
        } catch (Exception ex) {
            log.warn("Skipping Google Drive wall sync due to API error: {}", ex.getMessage());
            return Set.of();
        }
    }

    private Set<String> fetchActiveFolderFileIds(String folderId, String accessToken) {
        Set<String> ids = new HashSet<>();
        String sanitizedFolderId = folderId.replace("'", "\\'");
        String query = "'" + sanitizedFolderId + "' in parents and trashed = false";
        String pageToken = null;

        do {
            UriComponentsBuilder builder = UriComponentsBuilder.fromUriString(FILES_URL)
                    .queryParam("q", query)
                    .queryParam("fields", "nextPageToken,files(id)")
                    .queryParam("pageSize", 1000);
            if (pageToken != null && !pageToken.isBlank()) {
                builder.queryParam("pageToken", pageToken);
            }
            URI uri = builder.build().encode().toUri();

            JsonNode listJson = restClient.get()
                    .uri(uri)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                    .retrieve()
                    .body(JsonNode.class);

            if (listJson == null) {
                break;
            }
            JsonNode files = listJson.path("files");
            if (files.isArray()) {
                for (JsonNode fileNode : files) {
                    String id = fileNode.path("id").asText(null);
                    if (id != null && !id.isBlank()) {
                        ids.add(id);
                    }
                }
            }
            pageToken = listJson.path("nextPageToken").asText(null);
        } while (pageToken != null && !pageToken.isBlank());

        return ids;
    }

    private boolean isFileTrashedOrDeleted(String fileId, String accessToken) {
        try {
            URI uri = UriComponentsBuilder.fromUriString(FILES_URL + "/" + fileId)
                    .queryParam("fields", "id,trashed")
                    .build()
                    .encode()
                    .toUri();

            JsonNode fileJson = restClient.get()
                    .uri(uri)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                    .retrieve()
                    .body(JsonNode.class);

            return fileJson != null && fileJson.path("trashed").asBoolean(false);
        } catch (HttpClientErrorException.NotFound ex) {
            return true;
        } catch (Exception ex) {
            log.debug("Could not verify Google Drive file '{}': {}", fileId, ex.getMessage());
            return false;
        }
    }

    private void makeFilePubliclyViewable(String fileId, String accessToken) {
        restClient.post()
                .uri(FILES_URL + "/" + fileId + "/permissions")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("role", "reader", "type", "anyone"))
                .retrieve()
                .toBodilessEntity();
    }

    private byte[] buildMultipartRelatedBody(
            String boundary,
            String fileName,
            String contentType,
            byte[] fileBytes
    ) throws IOException {
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("name", fileName);
        if (properties.getFolderId() != null && !properties.getFolderId().isBlank()) {
            metadata.put("parents", List.of(properties.getFolderId().trim()));
        }
        String metadataJson = objectMapper.writeValueAsString(metadata);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
        out.write("Content-Type: application/json; charset=UTF-8\r\n\r\n".getBytes(StandardCharsets.UTF_8));
        out.write(metadataJson.getBytes(StandardCharsets.UTF_8));
        out.write(("\r\n--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(("Content-Type: " + contentType + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(fileBytes);
        out.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        return out.toByteArray();
    }

    private synchronized String getAccessToken() {
        if (cachedAccessToken != null && Instant.now().isBefore(tokenExpiresAt.minusSeconds(60))) {
            return cachedAccessToken;
        }

        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("client_id", properties.getClientId().trim());
        form.add("client_secret", properties.getClientSecret().trim());
        form.add("refresh_token", properties.getRefreshToken().trim());
        form.add("grant_type", "refresh_token");

        JsonNode tokenJson = restClient.post()
                .uri(TOKEN_URL)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .retrieve()
                .body(JsonNode.class);

        if (tokenJson == null || !tokenJson.hasNonNull("access_token")) {
            throw new IllegalStateException("Failed to obtain Google Drive access token from refresh token.");
        }

        this.cachedAccessToken = tokenJson.get("access_token").asText();
        long expiresIn = tokenJson.path("expires_in").asLong(3600);
        this.tokenExpiresAt = Instant.now().plusSeconds(expiresIn);
        return this.cachedAccessToken;
    }

    private static String extractFileId(String imageUrl) {
        Matcher matcher = DRIVE_ID_PATTERN.matcher(imageUrl);
        if (!matcher.find()) {
            return null;
        }
        return matcher.group(1) != null ? matcher.group(1) : matcher.group(2);
    }

    private void ensureConfigured() {
        if (!isConfigured()) {
            throw new IllegalStateException(
                    "Google Drive storage is not configured. Check GDRIVE_CLIENT_ID, GDRIVE_CLIENT_SECRET, and GDRIVE_REFRESH_TOKEN."
            );
        }
    }

    private boolean isConfigured() {
        return isNotBlank(properties.getClientId())
                && isNotBlank(properties.getClientSecret())
                && isNotBlank(properties.getRefreshToken());
    }

    private static boolean isNotBlank(String value) {
        return value != null && !value.isBlank();
    }
}
