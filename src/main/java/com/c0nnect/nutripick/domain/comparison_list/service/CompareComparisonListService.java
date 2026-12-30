package com.c0nnect.nutripick.domain.comparison_list.service;

import com.c0nnect.nutripick.domain.comparison_list.dto.request.BasisRequest;
import com.c0nnect.nutripick.domain.comparison_list.dto.request.CompareComparisonListRequest;
import com.c0nnect.nutripick.domain.comparison_list.dto.response.BasisResponse;
import com.c0nnect.nutripick.domain.comparison_list.dto.response.CompareComparisonListResponse;
import com.c0nnect.nutripick.domain.comparison_list.dto.response.CompareComparisonListResponse.ItemResponse;
import com.c0nnect.nutripick.domain.comparison_list.dto.response.CompareComparisonListResponse.NormalizationStatus;
import com.c0nnect.nutripick.domain.comparison_list.dto.response.CompareComparisonListResponse.NutrientValuesResponse;
import com.c0nnect.nutripick.domain.comparison_list.entity.ComparisonList;
import com.c0nnect.nutripick.domain.comparison_list.entity.ComparisonListItem;
import com.c0nnect.nutripick.domain.comparison_list.model.ComparisonBasisValue;
import com.c0nnect.nutripick.domain.comparison_list.repository.ComparisonListItemRepository;
import com.c0nnect.nutripick.domain.food.entity.Food;
import com.c0nnect.nutripick.domain.food.entity.FoodNutrition;
import com.c0nnect.nutripick.domain.food.entity.MissingStatus;
import com.c0nnect.nutripick.domain.food.model.Unit;
import com.c0nnect.nutripick.domain.food.repository.FoodNutritionRepository;
import com.c0nnect.nutripick.global.error.CustomException;
import com.c0nnect.nutripick.global.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class CompareComparisonListService {
    private static final NutrientValuesResponse EMPTY_NUTRIENTS = new NutrientValuesResponse(
            null, null, null, null, null, null, null, null, null, null, null
    );

    private final ComparisonListItemRepository comparisonListItemRepository;
    private final FoodNutritionRepository foodNutritionRepository;
    private final ComparisonAccessService comparisonAccessService;

    @Transactional(readOnly = true)
    public CompareComparisonListResponse compareComparisonList(Long userId, Long listId, CompareComparisonListRequest request) {
        ComparisonList list = comparisonAccessService.getOwnedComparisonList(userId, listId);

        if (request == null || request.basis() == null) {
            throw CustomException.forField(ErrorCode.INVALID_REQUEST, "basis", "비교 기준이 필요합니다.");
        }
        BasisRequest basis = normalizeBasis(request.basis());

        List<ComparisonListItem> items = comparisonListItemRepository.findAllWithFoodByComparisonList_IdOrderByDisplayOrderAsc(listId);
        if (items.isEmpty()) {
            throw CustomException.forField(ErrorCode.UNPROCESSABLE_ENTITY, "items", "비교목록에 비교할 식품이 없습니다.");
        }

        List<Long> foodIds = new ArrayList<>();

        for(ComparisonListItem item : items){
            foodIds.add(item.getFood().getId());
        }

        List<FoodNutrition> nutritionList = foodNutritionRepository.findAllById(foodIds);

        List<ItemResponse> responses = new ArrayList<>();

        Map<Long, FoodNutrition> nutritionByFoodId = new HashMap<>();
        for (FoodNutrition nutrition : nutritionList) {
            nutritionByFoodId.put(nutrition.getFoodId(), nutrition);
        }

        for(ComparisonListItem item : items){
            responses.add(toItemResponse(item.getFood(), nutritionByFoodId.get(item.getFood().getId()), basis));
        }

        return new CompareComparisonListResponse(listId, new BasisResponse(basis.value(), basis.unit()), responses);
    }

    private BasisRequest normalizeBasis(BasisRequest basis) {
        BigDecimal value = ComparisonBasisValue.normalize(basis.value());
        if (basis.unit() == null) {
            throw CustomException.forField(ErrorCode.INVALID_REQUEST, "basis.unit", "비교 기준 단위는 g 또는 mL여야 합니다.");
        }
        return new BasisRequest(value, basis.unit());
    }

    private ItemResponse toItemResponse(Food food, FoodNutrition nutrition, BasisRequest requestedBasis) {

        if (nutrition == null) {
            return new ItemResponse(food.getId(), food.getFoodName(), MissingStatus.ALL, NormalizationStatus.UNAVAILABLE, EMPTY_NUTRIENTS);
        }

        MissingStatus missingStatus = nutrition.getMissingStatus();
        if (!canNormalize(nutrition, requestedBasis.unit()) || missingStatus == MissingStatus.ALL) {
            return new ItemResponse(food.getId(), food.getFoodName(), missingStatus, NormalizationStatus.UNAVAILABLE, EMPTY_NUTRIENTS);
        }

        NutrientValuesResponse values = normalizeNutrients(nutrition, requestedBasis.value());
        NormalizationStatus status = missingStatus == MissingStatus.PARTIAL
                ? NormalizationStatus.PARTIAL : NormalizationStatus.AVAILABLE;
        return new ItemResponse(food.getId(), food.getFoodName(), missingStatus, status, values);
    }

    private boolean canNormalize(FoodNutrition nutrition, Unit requestedUnit) {
        BigDecimal originalValue = nutrition.getBasisValue();
        String originalUnit = nutrition.getBasisUnit();
        return originalValue != null && originalValue.signum() > 0
                && originalUnit != null && originalUnit.strip().equalsIgnoreCase(requestedUnit.name());
    }

    private NutrientValuesResponse normalizeNutrients(FoodNutrition nutrition, BigDecimal requestedValue) {
        BigDecimal originalValue = nutrition.getBasisValue();
        return new NutrientValuesResponse(
                normalizeNutrition(nutrition.getEnergy(), requestedValue, originalValue),
                normalizeNutrition(nutrition.getCarbohydrate(), requestedValue, originalValue),
                normalizeNutrition(nutrition.getProtein(), requestedValue, originalValue),
                normalizeNutrition(nutrition.getFat(), requestedValue, originalValue),
                normalizeNutrition(nutrition.getSugar(), requestedValue, originalValue),
                normalizeNutrition(nutrition.getSodium(), requestedValue, originalValue),
                normalizeNutrition(nutrition.getSaturatedFat(), requestedValue, originalValue),
                normalizeNutrition(nutrition.getTransFat(), requestedValue, originalValue),
                normalizeNutrition(nutrition.getCholesterol(), requestedValue, originalValue),
                normalizeNutrition(nutrition.getCalcium(), requestedValue, originalValue),
                normalizeNutrition(nutrition.getDietaryFiber(), requestedValue, originalValue)
        );
    }

    private BigDecimal normalizeNutrition(BigDecimal nutrient, BigDecimal requestedValue, BigDecimal originalValue) {
        if (nutrient == null) {
            return null;
        }
        return nutrient.multiply(requestedValue).divide(originalValue, 3, RoundingMode.HALF_UP);
    }
}
