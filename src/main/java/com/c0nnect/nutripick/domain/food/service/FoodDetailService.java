package com.c0nnect.nutripick.domain.food.service;

import com.c0nnect.nutripick.domain.favorite.entity.FavoriteId;
import com.c0nnect.nutripick.domain.favorite.repository.FavoriteRepository;
import com.c0nnect.nutripick.domain.food.dto.response.FoodDetailResponse;
import com.c0nnect.nutripick.domain.food.dto.response.FoodDetailResponse.BasisResponse;
import com.c0nnect.nutripick.domain.food.dto.response.FoodDetailResponse.NutrientValuesResponse;
import com.c0nnect.nutripick.domain.food.entity.Food;
import com.c0nnect.nutripick.domain.food.entity.FoodNutrition;
import com.c0nnect.nutripick.domain.food.entity.MissingStatus;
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
    private static final BasisResponse EMPTY_BASIS = new BasisResponse(null, null);
    private static final NutrientValuesResponse EMPTY_NUTRIENTS = new NutrientValuesResponse(
            null, null, null, null, null, null, null, null, null, null, null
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
                nutrition == null ? EMPTY_BASIS : new BasisResponse(nutrition.getBasisValue(), nutrition.getBasisUnit()),
                nutrition == null ? null : nutrition.getServingText(),
                nutrition == null ? EMPTY_NUTRIENTS : toNutrients(nutrition),
                nutrition == null ? MissingStatus.ALL : nutrition.getMissingStatus(),
                isFavorite
        );
    }

    private NutrientValuesResponse toNutrients(FoodNutrition nutrition) {
        return new NutrientValuesResponse(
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
                nutrition.getDietaryFiber()
        );
    }
}
