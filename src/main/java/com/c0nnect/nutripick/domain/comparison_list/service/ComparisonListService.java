package com.c0nnect.nutripick.domain.comparison_list.service;

import com.c0nnect.nutripick.domain.comparison_list.dto.reqeust.CreateComparisonListRequest;
import com.c0nnect.nutripick.domain.comparison_list.dto.response.CreateComparisonListResponse;

public interface ComparisonListService {
    CreateComparisonListResponse createComparisonList(Long userId, CreateComparisonListRequest request);
}
