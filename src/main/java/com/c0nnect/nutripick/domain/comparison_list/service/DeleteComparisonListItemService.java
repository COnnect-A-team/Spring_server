package com.c0nnect.nutripick.domain.comparison_list.service;

import com.c0nnect.nutripick.domain.comparison_list.entity.ComparisonList;
import com.c0nnect.nutripick.domain.comparison_list.entity.ListItem.ComparisonListItem;
import com.c0nnect.nutripick.domain.comparison_list.entity.ListItem.ComparisonListItemId;
import com.c0nnect.nutripick.domain.comparison_list.repository.ComparisonListItemRepository;
import com.c0nnect.nutripick.global.error.CustomException;
import com.c0nnect.nutripick.global.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class DeleteComparisonListItemService {
    private final ComparisonAccessService comparisonAccessService;
    private final ComparisonListItemRepository comparisonListItemRepository;

    @Transactional
    public void deleteComparisonListItem(Long userId, Long listId, Long foodId){
        ComparisonList list = comparisonAccessService.getOwnedComparisonList(userId, listId);

        ComparisonListItem item =
        comparisonListItemRepository.findById(new ComparisonListItemId(listId, foodId))
                .orElseThrow(
                        () -> CustomException.forField(
                                ErrorCode.NOT_FOUND,
                                "foodId",
                                "비교목록에 해당 식품이 존재하지 않습니다."
                        )
                );

        comparisonListItemRepository.delete(item);

        List<ComparisonListItem> items
                = comparisonListItemRepository.findAllByComparisonList_IdOrderByDisplayOrderAsc(listId);

        short displayOrder = 1;

        for(ComparisonListItem remainingItem : items){
            remainingItem.setDisplayOrder(displayOrder++);
        }

        list.touch();
    }
}
