package com.c0nnect.nutripick.domain.food.dto.response;

import com.c0nnect.nutripick.domain.food.entity.MissingStatus;

import java.math.BigDecimal;

public record FoodDetailResponse(
        Long foodId,
        String foodName,
        String manufacturerName,
        String foodCategory,
        String imageUrl,
        BasisResponse basis,
        String servingText,
        NutrientValuesResponse nutrients,
        MissingStatus missingStatus,
        boolean isFavorite
) {
    public record BasisResponse(
            BigDecimal value,
            String unit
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
}
