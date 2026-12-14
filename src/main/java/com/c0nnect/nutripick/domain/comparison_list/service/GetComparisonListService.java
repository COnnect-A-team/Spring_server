package com.c0nnect.nutripick.domain.comparison_list.service;

import com.c0nnect.nutripick.domain.comparison_list.dto.response.GetComparisonListResponse;
import com.c0nnect.nutripick.domain.comparison_list.entity.ComparisonList;
import com.c0nnect.nutripick.domain.comparison_list.repository.ComparisonListItemRepository;
import com.c0nnect.nutripick.domain.comparison_list.repository.ComparisonListRepository;
import com.c0nnect.nutripick.global.error.CustomException;
import com.c0nnect.nutripick.global.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class GetComparisonListService {
    private final ComparisonListRepository comparisonListRepository;
    private final ComparisonListItemRepository comparisonListItemRepository;

    public List<GetComparisonListResponse> getComparisonLists(Long id, String order){
        List<ComparisonList> comparisonLists;

        if(order == null || "desc".equals(order)){
            comparisonLists = comparisonListRepository.findAllByUser_IdOrderByUpdatedAtDesc(id);
        }
        else if ("asc".equals(order)){
            comparisonLists = comparisonListRepository.findAllByUser_IdOrderByUpdatedAtAsc(id);
        }
        else{
            throw CustomException.forField(
                    ErrorCode.INVALID_REQUEST,
                    "order",
                    "정렬 방향은 asc 또는 desc여야 합니다."
            );
        }
        
        List<GetComparisonListResponse> responses = new ArrayList<>();

        for(ComparisonList list : comparisonLists){
            long foodCount = comparisonListItemRepository.countByComparisonList_Id(list.getId());
            responses.add(new GetComparisonListResponse(list.getId(), list.getListName(), (short)foodCount, list.getUpdatedAt()));
        }

        return responses;
    }
}