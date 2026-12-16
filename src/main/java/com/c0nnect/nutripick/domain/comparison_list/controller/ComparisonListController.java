package com.c0nnect.nutripick.domain.comparison_list.controller;

import com.c0nnect.nutripick.domain.comparison_list.dto.reqeust.CreateComparisonListRequest;
import com.c0nnect.nutripick.domain.comparison_list.dto.response.ComparisonDetailResponse;
import com.c0nnect.nutripick.domain.comparison_list.dto.response.CreateComparisonListResponse;
import com.c0nnect.nutripick.domain.comparison_list.dto.response.ComparisonListResponse;
import com.c0nnect.nutripick.domain.comparison_list.service.ComparisonDetailService;
import com.c0nnect.nutripick.domain.comparison_list.service.CreateComparisonListService;
import com.c0nnect.nutripick.domain.comparison_list.service.ComparisonListService;
import com.c0nnect.nutripick.global.security.CurrentUserId;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/")
@SecurityRequirement(name = "bearerAuth")
public class ComparisonListController {
    private final CreateComparisonListService createComparisonListService;
    private final ComparisonListService ComparisonListService;
    private final ComparisonDetailService comparisonDetailService;

    @PostMapping("comparison-lists")
    public CreateComparisonListResponse CreateComparisonList(
            @CurrentUserId @Parameter(hidden = true) Long userId,
            @Valid @RequestBody CreateComparisonListRequest request){
        return createComparisonListService.createComparisonList(userId, request);
    }

    @GetMapping("comparison-lists")
    public List<ComparisonListResponse> ComparisonLists(
            @CurrentUserId @Parameter(hidden = true) Long userId,
            @RequestParam(name = "order", required = false) String order){
        return ComparisonListService.ComparisonLists(userId, order);
    }

    @GetMapping("comparison-lists/{listId}")
    public ComparisonDetailResponse ComparisonListDetail(
            @CurrentUserId @Parameter(hidden = true) Long userId,
            @PathVariable(name = "listId") Long listId){
        return comparisonDetailService.comparisonDetail(userId, listId);
    }

}
