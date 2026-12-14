package com.c0nnect.nutripick.domain.comparison_list.dto.response;

import java.time.OffsetDateTime;

public record GetComparisonListResponse(
        Long listId,
        String listName,
        short foodCount,
        OffsetDateTime updatedAt
) {
}
