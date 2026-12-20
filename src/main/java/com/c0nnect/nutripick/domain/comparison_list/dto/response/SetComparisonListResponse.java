package com.c0nnect.nutripick.domain.comparison_list.dto.response;

import com.c0nnect.nutripick.domain.food.model.BasisResponse;

import java.util.List;

public record SetComparisonListResponse(
        String listName,
        BasisResponse basis,
        List<NutrientResponse> nutrients
) {
}
