package com.c0nnect.nutripick.domain.comparison_list.dto.reqeust;

import jakarta.validation.constraints.NotNull;

public record AddFoodComparisonListRequest(
        @NotNull(message = "올바른 식품을 선택해주세요.") Long foodId
        ) {
}
