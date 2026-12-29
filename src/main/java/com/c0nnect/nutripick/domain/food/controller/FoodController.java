package com.c0nnect.nutripick.domain.food.controller;

import com.c0nnect.nutripick.domain.food.dto.response.FoodDetailResponse;
import com.c0nnect.nutripick.domain.food.service.FoodDetailService;
import com.c0nnect.nutripick.global.security.CurrentUserId;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/foods")
@SecurityRequirement(name = "bearerAuth")
public class FoodController {
    private final FoodDetailService foodDetailService;

    @GetMapping("/{foodId}")
    @ApiResponse(responseCode = "200", description = "식품 상세 조회")
    public FoodDetailResponse getFoodDetail(
            @CurrentUserId @Parameter(hidden = true) Long userId,
            @PathVariable("foodId") @Min(value = 1, message = "식품 ID는 1 이상이어야 합니다.") Long foodId) {
        return foodDetailService.getFoodDetail(userId, foodId);
    }
}
