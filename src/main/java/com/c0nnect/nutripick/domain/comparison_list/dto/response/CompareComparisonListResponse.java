package com.c0nnect.nutripick.domain.comparison_list.dto.response;

import com.c0nnect.nutripick.domain.food.entity.MissingStatus;

import java.math.BigDecimal;
import java.util.List;

public record CompareComparisonListResponse(
        Long listId,
        BasisResponse basis,
        List<ItemResponse> items
) {
    public record ItemResponse(
            Long foodId,
            String foodName,
            MissingStatus missingStatus,
            NormalizationStatus normalizationStatus,
            NutrientValuesResponse nutrients
    ) {}

    public record NutrientValuesResponse(
            BigDecimal energy,
            BigDecimal carbohydrate,
            BigDecimal protein,
            BigDecimal fat,
            BigDecimal sugar,
            BigDecimal sodium,
            BigDecimal saturatedFat,
            BigDecimal transFat,
            BigDecimal cholesterol,
            BigDecimal calcium,
            BigDecimal dietaryFiber
    ) {}

    public enum NormalizationStatus {
        AVAILABLE,
        PARTIAL,
        UNAVAILABLE
    }
}
