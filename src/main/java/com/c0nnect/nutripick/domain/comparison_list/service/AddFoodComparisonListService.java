package com.c0nnect.nutripick.domain.comparison_list.service;

import com.c0nnect.nutripick.domain.comparison_list.dto.reqeust.AddFoodComparisonListRequest;
import com.c0nnect.nutripick.domain.comparison_list.entity.ComparisonList;
import com.c0nnect.nutripick.domain.comparison_list.entity.ListItem.ComparisonListItem;
import com.c0nnect.nutripick.domain.comparison_list.entity.ListItem.ComparisonListItemId;
import com.c0nnect.nutripick.domain.comparison_list.repository.ComparisonListItemRepository;
import com.c0nnect.nutripick.domain.food.entity.Food;
import com.c0nnect.nutripick.domain.food.repository.FoodRepository;
import com.c0nnect.nutripick.global.error.CustomException;
import com.c0nnect.nutripick.global.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class AddFoodComparisonListService {
    private final FoodRepository foodRepository;
    private final ComparisonAccessService comparisonAccessService;
    private final ComparisonListItemRepository comparisonListItemRepository;

    @Transactional
    public void addFoodComparisonList(Long userId, Long listId, AddFoodComparisonListRequest request){
        Long foodId = request.foodId();

        ComparisonList list = comparisonAccessService.getOwnedComparisonList(userId, listId);

        Food food = foodRepository.findById(foodId).orElseThrow(
                () -> CustomException.forField(
                        ErrorCode.NOT_FOUND,
                        "foodId",
                        "잘못된 식품id입니다."
                )
        );

        long foodCount = comparisonListItemRepository.countByComparisonList_Id(listId);

        if(comparisonListItemRepository.existsById(new ComparisonListItemId(listId, foodId))){
            throw new CustomException(ErrorCode.DUPLICATE_COMPARISON_FOOD);
        }

        if(foodCount >= 10){
            throw new CustomException(ErrorCode.COMPARISON_LIST_FOOD_LIMIT_EXCEEDED);
        }

        //displayOrder 계산
        List<ComparisonListItem> foods
                = comparisonListItemRepository.findAllByComparisonList_IdOrderByDisplayOrderAsc(listId);

        short displayOrder;

        if(foods.isEmpty()){
            displayOrder = 1;
        } else{
            displayOrder = (short)(foods.getLast().getDisplayOrder() + 1);
        }

        ComparisonListItem item =
                ComparisonListItem.createLocal(
                        list,
                        food,
                        displayOrder
                );

        comparisonListItemRepository.save(item);
        list.touch(); // 비교목록 updatedAt 변경
    }
}
