package com.c0nnect.nutripick.domain.comparison_list.controller;

import com.c0nnect.nutripick.domain.comparison_list.dto.request.AddFoodComparisonListRequest;
import com.c0nnect.nutripick.domain.comparison_list.dto.request.CreateComparisonListRequest;
import com.c0nnect.nutripick.domain.comparison_list.dto.request.SetComparisonListRequest;
import com.c0nnect.nutripick.domain.comparison_list.dto.response.ComparisonDetailResponse;
import com.c0nnect.nutripick.domain.comparison_list.dto.response.ComparisonListResponse;
import com.c0nnect.nutripick.domain.comparison_list.dto.response.CreateComparisonListResponse;
import com.c0nnect.nutripick.domain.comparison_list.dto.response.SetComparisonListResponse;
import com.c0nnect.nutripick.domain.comparison_list.service.*;
import com.c0nnect.nutripick.global.security.CurrentUserId;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/comparison-lists")
@SecurityRequirement(name = "bearerAuth")
public class ComparisonListController {
    private final CreateComparisonListService createComparisonListService;
    private final ComparisonListService ComparisonListService;
    private final ComparisonDetailService comparisonDetailService;
    private final DeleteComparisonListService deleteComparisonListService;
    private final AddFoodComparisonListService addFoodComparisonListService;
    private final DeleteComparisonListItemService deleteComparisonListItemService;
    private final SetComparisonListService setComparisonListService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @ApiResponse(responseCode = "201", description = "비교 목록 생성")
    public CreateComparisonListResponse CreateComparisonList(
            @CurrentUserId @Parameter(hidden = true) Long userId,
            @Valid @RequestBody CreateComparisonListRequest request){
        return createComparisonListService.createComparisonList(userId, request);
    }

    @GetMapping
    @ApiResponse(responseCode = "200", description = "비교 목록 전체 조회")
    public List<ComparisonListResponse> ComparisonLists(
            @CurrentUserId @Parameter(hidden = true) Long userId,
            @RequestParam(name = "order", required = false) String order){
        return ComparisonListService.ComparisonLists(userId, order);
    }

    @GetMapping("/{listId}")
    @ApiResponse(responseCode = "200", description = "비교 목록 상세 조회")
    public ComparisonDetailResponse ComparisonListDetail(
            @CurrentUserId @Parameter(hidden = true) Long userId,
            @PathVariable(name = "listId") Long listId){
        return comparisonDetailService.comparisonDetail(userId, listId);
    }

    @PatchMapping("/{listId}")
    @ApiResponse(responseCode = "200", description = "비교 목록 수정")
    public SetComparisonListResponse setComparisonList(
            @CurrentUserId @Parameter(hidden = true) Long userId,
            @PathVariable(name = "listId") Long listId,
            @RequestBody @Valid SetComparisonListRequest request){
        return setComparisonListService.setComparisonList(userId, listId, request);
    }

    @DeleteMapping("/{listId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @ApiResponse(responseCode = "204", description = "비교 목록 삭제")
    public void DeleteComparisonList(
            @CurrentUserId @Parameter(hidden = true) Long userId,
            @PathVariable(name = "listId") Long listId){
        deleteComparisonListService.deleteComparisonList(userId, listId);
    }

    @PostMapping("/{listId}/foods")
    @ResponseStatus(HttpStatus.CREATED)
    @ApiResponse(responseCode = "201", description = "비교 목록에 식품 추가")
    public void AddFoodComparisonList(
            @CurrentUserId @Parameter(hidden = true) Long userId,
            @PathVariable(name = "listId") Long listId,
            @Valid @RequestBody AddFoodComparisonListRequest request){
        addFoodComparisonListService.addFoodComparisonList(userId, listId, request);
    }

    @DeleteMapping("/{listId}/foods/{foodId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @ApiResponse(responseCode = "204", description = "비교 목록에서 식품 삭제")
    public void DeleteComparisonListItem(
            @CurrentUserId @Parameter(hidden = true) Long userId,
            @PathVariable(name = "listId") Long listId,
            @PathVariable(name = "foodId") Long foodId){
        deleteComparisonListItemService.deleteComparisonListItem(userId, listId, foodId);
    }
}
