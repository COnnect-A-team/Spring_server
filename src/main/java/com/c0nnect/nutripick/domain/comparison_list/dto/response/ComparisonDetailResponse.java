package com.c0nnect.nutripick.domain.comparison_list.dto.response;

import com.c0nnect.nutripick.domain.comparison_list.model.NutrientCode;
import com.c0nnect.nutripick.domain.food.model.BasisResponse;
import com.c0nnect.nutripick.domain.user.model.NutrientSelection;

import java.math.BigDecimal;
import java.util.List;

public record ComparisonDetailResponse(
        Long listId,
        String listName,
        long foodCount,
        BasisResponse basis,
        List<NutrientResponse> nutrients,
        List<FoodResponse> foods
) {
    public record NutrientResponse(
            NutrientCode nutrientCode,
            NutrientSelection.Priority priority,
            NutrientSelection.Direction direction
    ){}

    public record FoodResponse(
            Long foodId,
            String foodName,
            String foodCategory,
            short displayOrder,
            String imageUrl,
            CapacityResponse capacity

    ){}

    public record CapacityResponse(
            BigDecimal value,
            String unit
    ){}
}
