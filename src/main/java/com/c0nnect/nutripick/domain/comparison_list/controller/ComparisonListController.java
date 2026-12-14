package com.c0nnect.nutripick.domain.comparison_list.controller;

import com.c0nnect.nutripick.domain.comparison_list.dto.reqeust.CreateComparisonListRequest;
import com.c0nnect.nutripick.domain.comparison_list.dto.response.CreateComparisonListResponse;
import com.c0nnect.nutripick.domain.comparison_list.dto.response.GetComparisonListResponse;
import com.c0nnect.nutripick.domain.comparison_list.service.CreateComparisonListService;
import com.c0nnect.nutripick.domain.comparison_list.service.GetComparisonListService;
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
    private final GetComparisonListService getComparisonListService;

    @PostMapping("comparison-lists")
    public CreateComparisonListResponse CreateComparisonList(
            @CurrentUserId @Parameter(hidden = true) Long userId,
            @Valid @RequestBody CreateComparisonListRequest request){
        return createComparisonListService.createComparisonList(userId, request);
    }

    @GetMapping("comparison-lists")
    public List<GetComparisonListResponse> GetComparisonLists(
            @CurrentUserId @Parameter(hidden = true) Long userId,
            @RequestParam(name = "order", required = false) String order){
        return getComparisonListService.getComparisonLists(userId, order);
    }

}
