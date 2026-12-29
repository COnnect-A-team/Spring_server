package com.c0nnect.nutripick.domain.food.dto.response;

import com.c0nnect.nutripick.domain.food.entity.MissingStatus;
import com.c0nnect.nutripick.domain.food.model.FoodNormalizationStatus;

import java.math.BigDecimal;

public record FoodDetailResponse(
        Long foodId,
        String foodName,
        String manufacturerName,
        String foodCategory,
        String imageUrl,
        NutritionResponse nutrition,
        boolean isFavorite
) {
    public record BasisResponse(
            BigDecimal value,
            String unit,
            String text
    ) {}

    public record NutritionResponse(
            BasisResponse basis,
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
            BigDecimal dietaryFiber,
            DailyValuePctResponse dailyValuePct,
            MissingStatus missingStatus,
            FoodNormalizationStatus normalizationStatus
    ) {}

    public record DailyValuePctResponse(
            BigDecimal carbohydrate,
            BigDecimal protein,
            BigDecimal fat,
            BigDecimal sugar,
            BigDecimal sodium,
            BigDecimal saturatedFat,
            BigDecimal cholesterol,
            BigDecimal calcium,
            BigDecimal dietaryFiber
    ) {}
}
