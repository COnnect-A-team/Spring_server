package com.c0nnect.nutripick.domain.comparison_list.dto.response;

import java.time.OffsetDateTime;

public record ComparisonListResponse(
        Long listId,
        String listName,
        long foodCount,
        OffsetDateTime updatedAt
) {
}
