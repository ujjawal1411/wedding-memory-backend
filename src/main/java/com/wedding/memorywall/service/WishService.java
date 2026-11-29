package com.wedding.memorywall.service;

import com.wedding.memorywall.dto.WishResponse;
import com.wedding.memorywall.entity.Wish;
import com.wedding.memorywall.exception.ResourceNotFoundException;
import com.wedding.memorywall.repository.WishRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Set;

@Service
public class WishService {

    private static final int MAX_NAME_LENGTH = 100;
    private static final int MAX_RELATION_LENGTH = 100;
    private static final int MAX_MESSAGE_LENGTH = 2000;

    private final WishRepository wishRepository;
    private final ImageStorageService imageStorageService;

    public WishService(WishRepository wishRepository, ImageStorageService imageStorageService) {
        this.wishRepository = wishRepository;
        this.imageStorageService = imageStorageService;
    }

    @Transactional
    public List<WishResponse> getAllWishes() {
        List<Wish> wishes = wishRepository.findAllByOrderByCreatedAtDesc();
        List<String> imageUrls = wishes.stream()
                .map(Wish::getImageUrl)
                .filter(url -> url != null && !url.isBlank())
                .toList();

        Set<String> removedUrls = imageStorageService.findRemovedImageUrls(imageUrls);
        if (!removedUrls.isEmpty()) {
            List<Wish> toRemove = wishes.stream()
                    .filter(w -> w.getImageUrl() != null && removedUrls.contains(w.getImageUrl()))
                    .toList();
            wishRepository.deleteAll(toRemove);
            wishes = wishes.stream()
                    .filter(w -> w.getImageUrl() == null || !removedUrls.contains(w.getImageUrl()))
                    .toList();
        }

        return wishes.stream()
                .map(WishResponse::from)
                .toList();
    }

    @Transactional
    public WishResponse createWish(String guestName, String relation, String message, MultipartFile photo) {
        String cleanName = requireTrimmed(guestName, "Guest name is required.", MAX_NAME_LENGTH, "Guest name");
        String cleanMessage = requireTrimmed(message, "Wedding wish message is required.", MAX_MESSAGE_LENGTH, "Message");
        String cleanRelation = normalizeOptional(relation, MAX_RELATION_LENGTH, "Relation");

        String imageUrl = null;
        if (photo != null && !photo.isEmpty()) {
            imageUrl = imageStorageService.uploadImage(photo);
        }

        try {
            Wish saved = wishRepository.save(new Wish(cleanName, cleanRelation, cleanMessage, imageUrl));
            return WishResponse.from(saved);
        } catch (RuntimeException ex) {
            if (imageUrl != null) {
                imageStorageService.deleteImageByUrl(imageUrl);
            }
            throw ex;
        }
    }

    @Transactional
    public void deleteWish(Long id) {
        Wish wish = wishRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Wish not found with id: " + id));

        String imageUrl = wish.getImageUrl();
        wishRepository.delete(wish);
        imageStorageService.deleteImageByUrl(imageUrl);
    }

    private static String requireTrimmed(String value, String requiredMsg, int maxLen, String fieldLabel) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException(requiredMsg);
        }
        String trimmed = value.trim();
        if (trimmed.length() > maxLen) {
            throw new IllegalArgumentException(fieldLabel + " must be " + maxLen + " characters or fewer.");
        }
        return trimmed;
    }

    private static String normalizeOptional(String value, int maxLen, String fieldLabel) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.length() > maxLen) {
            throw new IllegalArgumentException(fieldLabel + " must be " + maxLen + " characters or fewer.");
        }
        return trimmed;
    }
}
