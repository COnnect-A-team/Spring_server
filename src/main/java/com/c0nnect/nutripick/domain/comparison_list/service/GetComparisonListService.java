package com.c0nnect.nutripick.domain.comparison_list.service;

import com.c0nnect.nutripick.domain.comparison_list.dto.response.ComparisonListResponse;
import com.c0nnect.nutripick.domain.comparison_list.entity.ComparisonList;
import com.c0nnect.nutripick.domain.comparison_list.repository.ComparisonListItemRepository;
import com.c0nnect.nutripick.domain.comparison_list.repository.ComparisonListRepository;
import com.c0nnect.nutripick.global.error.CustomException;
import com.c0nnect.nutripick.global.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class GetComparisonListService {
    private final ComparisonListRepository comparisonListRepository;
    private final ComparisonListItemRepository comparisonListItemRepository;

    public List<ComparisonListResponse> getComparisonLists(Long userId, String order){
        List<ComparisonList> comparisonLists;

        if(order == null || "desc".equals(order)){
            comparisonLists = comparisonListRepository.findAllByUser_IdOrderByUpdatedAtDesc(userId);
        }
        else if ("asc".equals(order)){
            comparisonLists = comparisonListRepository.findAllByUser_IdOrderByUpdatedAtAsc(userId);
        }
        else{
            throw CustomException.forField(
                    ErrorCode.INVALID_REQUEST,
                    "order",
                    "정렬 방향은 asc 또는 desc여야 합니다."
            );
        }

        if(comparisonLists.isEmpty()){
            return List.of();
        }
        
        List<ComparisonListResponse> responses = new ArrayList<>();

        List<Long> listIds = new ArrayList<>();

        for(ComparisonList comparisonList : comparisonLists){
            listIds.add(comparisonList.getId());
        }

        Map<Long, Long> foodCountByListId = new HashMap<>();
        for (var count : comparisonListItemRepository.countFoodsByListIds(listIds)) {
            foodCountByListId.put(count.getListId(), count.getFoodCount());
        }

        for(ComparisonList list : comparisonLists){
            responses.add(new ComparisonListResponse(list.getId(), list.getListName(), foodCountByListId.getOrDefault(list.getId(), 0L), list.getUpdatedAt()));
        }

        return responses;
    }
}