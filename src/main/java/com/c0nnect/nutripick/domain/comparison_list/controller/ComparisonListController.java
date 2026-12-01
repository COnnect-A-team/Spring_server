package com.c0nnect.nutripick.domain.comparison_list.controller;

import com.c0nnect.nutripick.domain.comparison_list.dto.reqeust.CreateComparisonListRequest;
import com.c0nnect.nutripick.domain.comparison_list.dto.response.CreateComparisonListResponse;
import com.c0nnect.nutripick.domain.comparison_list.service.ComparisonListService;
import com.c0nnect.nutripick.global.security.CurrentUserId;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/")
@SecurityRequirement(name = "bearerAuth")
public class ComparisonListController {
    private final ComparisonListService comparisonListService;

    @PostMapping("comparison-lists")
    public CreateComparisonListResponse CreateComparisonList(
            @CurrentUserId @Parameter(hidden = true) Long userId,
            @Valid @RequestBody CreateComparisonListRequest request){
        return comparisonListService.createComparisonList(userId, request);
    }

}
