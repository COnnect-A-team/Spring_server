package com.c0nnect.nutripick.domain.food.service;

import com.c0nnect.nutripick.domain.favorite.entity.FavoriteId;
import com.c0nnect.nutripick.domain.favorite.repository.FavoriteRepository;
import com.c0nnect.nutripick.domain.food.dto.response.FoodDetailResponse;
import com.c0nnect.nutripick.domain.food.dto.response.FoodDetailResponse.BasisResponse;
import com.c0nnect.nutripick.domain.food.dto.response.FoodDetailResponse.DailyValuePctResponse;
import com.c0nnect.nutripick.domain.food.dto.response.FoodDetailResponse.NutritionResponse;
import com.c0nnect.nutripick.domain.food.entity.Food;
import com.c0nnect.nutripick.domain.food.entity.FoodNutrition;
import com.c0nnect.nutripick.domain.food.entity.MissingStatus;
import com.c0nnect.nutripick.domain.food.model.DailyValue;
import com.c0nnect.nutripick.domain.food.model.FoodNormalizationStatus;
import com.c0nnect.nutripick.domain.food.repository.FoodNutritionRepository;
import com.c0nnect.nutripick.domain.food.repository.FoodRepository;
import com.c0nnect.nutripick.global.error.CustomException;
import com.c0nnect.nutripick.global.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class FoodDetailService {
    private static final DailyValuePctResponse EMPTY_DAILY_VALUES = new DailyValuePctResponse(
            null, null, null, null, null, null, null, null, null
    );
    private static final NutritionResponse EMPTY_NUTRITION = new NutritionResponse(
            new BasisResponse(null, null, null),
            null, null, null, null, null, null, null, null, null, null, null,
            EMPTY_DAILY_VALUES, MissingStatus.ALL, FoodNormalizationStatus.UNAVAILABLE
    );

    private final FoodRepository foodRepository;
    private final FoodNutritionRepository foodNutritionRepository;
    private final FavoriteRepository favoriteRepository;

    @Transactional(readOnly = true)
    public FoodDetailResponse getFoodDetail(Long userId, Long foodId) {
        Food food = foodRepository.findById(foodId)
                .orElseThrow(() -> CustomException.forField(
                        ErrorCode.NOT_FOUND, "foodId", "해당 식품을 찾을 수 없습니다."
                ));
        FoodNutrition nutrition = foodNutritionRepository.findById(foodId).orElse(null);
        boolean isFavorite = favoriteRepository.existsById(new FavoriteId(userId, foodId));

        return new FoodDetailResponse(
                food.getId(),
                food.getFoodName(),
                food.getManufacturerName(),
                food.getFoodCategory(),
                null,
                nutrition == null ? EMPTY_NUTRITION : toNutrition(nutrition),
                isFavorite
        );
    }

    private NutritionResponse toNutrition(FoodNutrition nutrition) {
        return new NutritionResponse(
                new BasisResponse(nutrition.getBasisValue(), nutrition.getBasisUnit(), nutrition.getServingText()),
                nutrition.getEnergy(),
                nutrition.getCarbohydrate(),
                nutrition.getProtein(),
                nutrition.getFat(),
                nutrition.getSugar(),
                nutrition.getSodium(),
                nutrition.getSaturatedFat(),
                nutrition.getTransFat(),
                nutrition.getCholesterol(),
                nutrition.getCalcium(),
                nutrition.getDietaryFiber(),
                toDailyValuePct(nutrition),
                nutrition.getMissingStatus(),
                FoodNormalizationStatus.from(nutrition.getBasisValue(), nutrition.getBasisUnit(), nutrition.getMissingStatus())
        );
    }

    private DailyValuePctResponse toDailyValuePct(FoodNutrition nutrition) {
        if (nutrition.getBasisValue() == null || nutrition.getBasisValue().signum() <= 0
                || nutrition.getBasisUnit() == null || nutrition.getBasisUnit().isBlank()) {
            return EMPTY_DAILY_VALUES;
        }

        return new DailyValuePctResponse(
                DailyValue.CARBOHYDRATE.percentage(nutrition.getCarbohydrate()),
                DailyValue.PROTEIN.percentage(nutrition.getProtein()),
                DailyValue.FAT.percentage(nutrition.getFat()),
                DailyValue.SUGAR.percentage(nutrition.getSugar()),
                DailyValue.SODIUM.percentage(nutrition.getSodium()),
                DailyValue.SATURATED_FAT.percentage(nutrition.getSaturatedFat()),
                DailyValue.CHOLESTEROL.percentage(nutrition.getCholesterol()),
                DailyValue.CALCIUM.percentage(nutrition.getCalcium()),
                DailyValue.DIETARY_FIBER.percentage(nutrition.getDietaryFiber())
        );
    }
}
