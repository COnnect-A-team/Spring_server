package com.c0nnect.nutripick.domain.comparison_list.service;

import com.c0nnect.nutripick.domain.comparison_list.dto.response.BasisResponse;
import com.c0nnect.nutripick.domain.comparison_list.dto.response.ComparisonDetailResponse;
import com.c0nnect.nutripick.domain.comparison_list.dto.response.NutrientResponse;
import com.c0nnect.nutripick.domain.comparison_list.entity.ComparisonList;
import com.c0nnect.nutripick.domain.comparison_list.entity.ComparisonListItem;
import com.c0nnect.nutripick.domain.comparison_list.entity.ComparisonListNutrient;
import com.c0nnect.nutripick.domain.comparison_list.repository.ComparisonListItemRepository;
import com.c0nnect.nutripick.domain.comparison_list.repository.ComparisonListNutrientRepository;
import com.c0nnect.nutripick.domain.food.entity.Food;
import com.c0nnect.nutripick.domain.food.model.NutrientCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class GetComparisonDetailService {
    private final ComparisonListItemRepository comparisonListItemRepository;
    private final ComparisonListNutrientRepository comparisonListNutrientRepository;
    private final ComparisonAccessService comparisonAccessService;

    @Transactional(readOnly = true)
    public ComparisonDetailResponse getComparisonDetail(long userId, long listId){
        ComparisonList list = comparisonAccessService.getOwnedComparisonList(userId, listId);

        BasisResponse basis = new BasisResponse(list.getBasisValue(), list.getBasisUnit()); // 비교값

        List<ComparisonListNutrient> nutrients = // 해당 비교목록의 관심영양성분 리스트
                comparisonListNutrientRepository.findByComparisonList_IdOrderByDisplayOrder(listId);

        List<NutrientResponse> nutrientResponses = new ArrayList<>();

        for(ComparisonListNutrient nutrient : nutrients){ // 각 영양성분 선호정보 하나씩 꺼내서 응답용 객체배열에 추가
            nutrientResponses.add(new NutrientResponse(
                    NutrientCode.fromCode(nutrient.getId().getNutrientCode()),
                    nutrient.getPriority(),
                    nutrient.getDirection()
            ));
        }

        List<ComparisonListItem> items = // 해당 비교목록의 식품들
                comparisonListItemRepository.findAllWithFoodByComparisonList_IdOrderByDisplayOrderAsc(listId);

        // 응답용 식품정보 객체배열
        List<ComparisonDetailResponse.FoodResponse> foodResponses = new ArrayList<>();

        for(ComparisonListItem item : items){
            Food food = item.getFood();

            foodResponses.add(new ComparisonDetailResponse.FoodResponse(
                    food.getId(),
                    food.getFoodName(),
                    food.getFoodCategory(),
                    item.getDisplayOrder(),
                    null, // 이미지 url api 호출 및 저장 코드 완성 후 수정 예정
                    null // foodDetail 엔티티 개발 후 수정 예정
            ));
        }

        return new ComparisonDetailResponse(
                listId,
                list.getListName(),
                items.size(),
                basis,
                nutrientResponses,
                foodResponses
        );
    }
}
