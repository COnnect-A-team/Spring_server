package com.c0nnect.nutripick.domain.favorite.dto.response;

import java.time.OffsetDateTime;
import java.util.List;

public record FavoriteListResponse(
        List<FavoriteItem> items,
        int page,
        int size,
        long totalElements,
        int totalPages
) {
    public record FavoriteItem(
            Long foodId,
            String foodName,
            String manufacturerName,
            String foodCategory,
            String imageUrl,
            OffsetDateTime createdAt
    ) {}
}
