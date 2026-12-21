package com.c0nnect.nutripick.domain.favorite.controller;

import com.c0nnect.nutripick.domain.favorite.dto.response.AddFavoriteResponse;
import com.c0nnect.nutripick.domain.favorite.dto.response.DeleteFavoriteResponse;
import com.c0nnect.nutripick.domain.favorite.dto.response.FavoriteListResponse;
import com.c0nnect.nutripick.domain.favorite.service.FavoriteService;
import com.c0nnect.nutripick.global.security.CurrentUserId;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/favorites")
@SecurityRequirement(name = "bearerAuth")
public class FavoriteController {

    private final FavoriteService favoriteService;

    @PostMapping("/{foodId}")
    @ResponseStatus(HttpStatus.CREATED)
    @ApiResponse(responseCode = "201", description = "즐겨찾기 추가")
    public AddFavoriteResponse addFavorite(
            @CurrentUserId @Parameter(hidden = true) Long userId,
            @PathVariable("foodId") Long foodId) {
        return favoriteService.addFavorite(userId, foodId);
    }

    @GetMapping
    public FavoriteListResponse getFavorites(
            @CurrentUserId @Parameter(hidden = true) Long userId,
            @RequestParam(name = "page", defaultValue = "0") @Min(0) int page,
            @RequestParam(name = "size", defaultValue = "20") @Min(1) @Max(100) int size) {
        return favoriteService.getFavorites(userId, page, size);
    }

    @DeleteMapping("/{foodId}")
    public DeleteFavoriteResponse deleteFavorite(
            @CurrentUserId @Parameter(hidden = true) Long userId,
            @PathVariable("foodId") Long foodId) {
        return favoriteService.deleteFavorite(userId, foodId);
    }
}
