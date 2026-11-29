package com.wedding.memorywall.service;

import org.springframework.web.multipart.MultipartFile;

import java.util.Collection;
import java.util.Set;

public interface ImageStorageService {

    String uploadImage(MultipartFile file);

    void deleteImageByUrl(String imageUrl);

    /**
     * Returns any image URLs from the given collection whose underlying file
     * no longer exists or has been trashed in the storage provider.
     */
    default Set<String> findRemovedImageUrls(Collection<String> imageUrls) {
        return Set.of();
    }
}
