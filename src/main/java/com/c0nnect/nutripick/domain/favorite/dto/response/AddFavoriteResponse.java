package com.c0nnect.nutripick.domain.favorite.dto.response;

import java.time.OffsetDateTime;

public record AddFavoriteResponse(
        Long userId,
        Long foodId,
        OffsetDateTime createdAt
) {}
