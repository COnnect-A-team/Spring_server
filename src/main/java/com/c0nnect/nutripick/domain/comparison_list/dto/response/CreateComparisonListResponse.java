package com.c0nnect.nutripick.domain.comparison_list.dto.response;

import com.c0nnect.nutripick.domain.food.model.Unit;
import com.c0nnect.nutripick.domain.user.model.NutrientSelection;

import java.math.BigDecimal;
import java.util.List;

public record CreateComparisonListResponse(
        Long listId,

        String listName,

        BasisResponse basis,

        List<NutrientResponse> nutrients
) {
    public record BasisResponse(
            BigDecimal value,
            Unit unit
    ){}

    public record NutrientResponse(
            String nutrientCode,
            NutrientSelection.Priority priority,
            NutrientSelection.Direction direction
    ){}
}
