package com.c0nnect.nutripick.domain.comparison_list.service;

import com.c0nnect.nutripick.domain.comparison_list.dto.response.ComparisonDetailResponse;
import com.c0nnect.nutripick.domain.comparison_list.entity.ComparisonList;
import com.c0nnect.nutripick.domain.comparison_list.entity.ListItem.ComparisonListItem;
import com.c0nnect.nutripick.domain.comparison_list.entity.ListNutrient.ComparisonListNutrient;
import com.c0nnect.nutripick.domain.comparison_list.model.NutrientCode;
import com.c0nnect.nutripick.domain.comparison_list.repository.ComparisonListItemRepository;
import com.c0nnect.nutripick.domain.comparison_list.repository.ComparisonListNutrientRepository;
import com.c0nnect.nutripick.domain.comparison_list.repository.ComparisonListRepository;
import com.c0nnect.nutripick.domain.food.entity.Food;
import com.c0nnect.nutripick.domain.food.model.BasisResponse;
import com.c0nnect.nutripick.domain.food.repository.FoodNutritionRepository;
import com.c0nnect.nutripick.global.error.CustomException;
import com.c0nnect.nutripick.global.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ComparisonDetailService {
    private final ComparisonListRepository comparisonListRepository;
    private final ComparisonListItemRepository comparisonListItemRepository;
    private final ComparisonListNutrientRepository comparisonListNutrientRepository;
    private final FoodNutritionRepository foodNutritionRepository;

    @Transactional(readOnly = true)
    public ComparisonDetailResponse comparisonDetail(long userId, long listId){
        ComparisonList list =  comparisonListRepository.findById(listId) // 비교목록 존재 여부 확인
                .orElseThrow(
                        () -> CustomException.forField(
                                ErrorCode.NOT_FOUND,
                                "listId",
                                "해당 비교목록을 찾을 수 없습니다."
                        )
        );

        if(!list.getUser().getId().equals(userId)){ // 비교목록 소유 여부 확인
            throw new CustomException(ErrorCode.FORBIDDEN);
        }

        long foodCount = comparisonListItemRepository.countByComparisonList_Id(listId); // 식품 개수

        BasisResponse basis = new BasisResponse(list.getBasisValue(), list.getBasisUnit()); // 비교값

        List<ComparisonListNutrient> nutrients = // 해당 비교목록의 관심영양성분 리스트
                comparisonListNutrientRepository.findByComparisonList_IdOrderByDisplayOrder(listId);

        List<ComparisonDetailResponse.NutrientResponse> nutrientResponses = new ArrayList<>();

        for(ComparisonListNutrient nutrient : nutrients){ // 각 영양성분 선호정보 하나씩 꺼내서 응답용 객체배열에 추가
            nutrientResponses.add(new ComparisonDetailResponse.NutrientResponse(
                    NutrientCode.fromCode(nutrient.getId().getNutrientCode()),
                    nutrient.getPriority(),
                    nutrient.getDirection()
            ));
        }

        List<ComparisonListItem> items = // 해당 비교목록의 식품들
                comparisonListItemRepository.findAllByComparisonList_IdOrderByDisplayOrderAsc(listId);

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
                foodCount,
                basis,
                nutrientResponses,
                foodResponses
        );
    }
}
