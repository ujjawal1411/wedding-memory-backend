package com.wedding.memorywall.dto;

import com.wedding.memorywall.entity.Wish;

import java.time.Instant;

public record WishResponse(
        Long id,
        String guestName,
        String relation,
        String message,
        String imageUrl,
        Instant createdAt
) {
    public static WishResponse from(Wish wish) {
        return new WishResponse(
                wish.getId(),
                wish.getGuestName(),
                wish.getRelation(),
                wish.getMessage(),
                wish.getImageUrl(),
                wish.getCreatedAt()
        );
    }
}
