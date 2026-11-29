package com.wedding.memorywall.controller;

import com.wedding.memorywall.dto.WishResponse;
import com.wedding.memorywall.service.WishService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/wishes")
public class WishController {

    private final WishService wishService;
    private final String configuredAdminKey;

    public WishController(
            WishService wishService,
            @Value("${app.admin.key:}") String configuredAdminKey
    ) {
        this.wishService = wishService;
        this.configuredAdminKey = configuredAdminKey;
    }

    @GetMapping
    public ResponseEntity<List<WishResponse>> getAllWishes() {
        return ResponseEntity.ok(wishService.getAllWishes());
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<WishResponse> createWish(
            @RequestParam("guestName") String guestName,
            @RequestParam(value = "relation", required = false) String relation,
            @RequestParam("message") String message,
            @RequestParam(value = "photo", required = false) MultipartFile photo
    ) {
        WishResponse created = wishService.createWish(guestName, relation, message, photo);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<?> deleteWish(
            @PathVariable Long id,
            @RequestHeader(value = "X-Admin-Key", required = false) String providedAdminKey
    ) {
        if (configuredAdminKey == null || configuredAdminKey.isBlank()) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Map.of("error", "Admin moderation is not configured on the server."));
        }

        if (providedAdminKey == null || !constantTimeEquals(configuredAdminKey, providedAdminKey)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Invalid or missing X-Admin-Key header."));
        }

        wishService.deleteWish(id);
        return ResponseEntity.noContent().build();
    }

    private static boolean constantTimeEquals(String expected, String actual) {
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                actual.getBytes(StandardCharsets.UTF_8)
        );
    }
}
