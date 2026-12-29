package com.c0nnect.nutripick.domain.comparison_list.service;

import com.c0nnect.nutripick.domain.comparison_list.entity.ComparisonList;
import com.c0nnect.nutripick.domain.comparison_list.repository.ComparisonListRepository;
import com.c0nnect.nutripick.global.error.CustomException;
import com.c0nnect.nutripick.global.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ComparisonAccessService {
    private final ComparisonListRepository comparisonListRepository;

    public ComparisonList getOwnedComparisonListForUpdate(Long userId, Long listId){
        ComparisonList list = comparisonListRepository.findForUpdateById(listId);

        checkListAndUser(list, userId);

        return list;
    }

    public ComparisonList getOwnedComparisonList(Long userId, Long listId){
        ComparisonList list = comparisonListRepository.findById(listId).orElse(null);

        checkListAndUser(list, userId);

        return list;
    }

    private void checkListAndUser(ComparisonList list, Long userId){
        if(list == null){
            throw CustomException.forField(
                    ErrorCode.NOT_FOUND,
                    "listId",
                    "해당 비교목록은 존재하지 않습니다."
            );
        }

        if(!list.getUser().getId().equals(userId)){
            throw new CustomException(ErrorCode.FORBIDDEN);
        }
    }
}
