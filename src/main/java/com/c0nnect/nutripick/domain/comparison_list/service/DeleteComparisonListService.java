package com.c0nnect.nutripick.domain.comparison_list.service;

import com.c0nnect.nutripick.domain.comparison_list.entity.ComparisonList;
import com.c0nnect.nutripick.domain.comparison_list.entity.ComparisonListItem;
import com.c0nnect.nutripick.domain.comparison_list.entity.ComparisonListNutrient;
import com.c0nnect.nutripick.domain.comparison_list.repository.ComparisonListItemRepository;
import com.c0nnect.nutripick.domain.comparison_list.repository.ComparisonListNutrientRepository;
import com.c0nnect.nutripick.domain.comparison_list.repository.ComparisonListRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class DeleteComparisonListService {
    private final ComparisonAccessService comparisonAccessService;
    private final ComparisonListRepository comparisonListRepository;
    private final ComparisonListItemRepository comparisonListItemRepository;
    private final ComparisonListNutrientRepository comparisonListNutrientRepository;

    @Transactional
    public void deleteComparisonList(Long userId, Long listId){
        ComparisonList list = comparisonAccessService.getOwnedComparisonListForUpdate(userId, listId);

        List<ComparisonListItem> items
                = comparisonListItemRepository.findAllByComparisonList_IdOrderByDisplayOrderAsc(listId);

        for(ComparisonListItem item : items){
            comparisonListItemRepository.delete(item);
        }

        List<ComparisonListNutrient> nutrients
                = comparisonListNutrientRepository.findByComparisonList_IdOrderByDisplayOrder(listId);

        for(ComparisonListNutrient nutrient : nutrients){
            comparisonListNutrientRepository.delete(nutrient);
        }

        comparisonListRepository.delete(list);
    }
}
