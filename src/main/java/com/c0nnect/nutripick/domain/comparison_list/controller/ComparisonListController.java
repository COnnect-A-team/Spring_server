package com.c0nnect.nutripick.domain.comparison_list.controller;

import com.c0nnect.nutripick.domain.comparison_list.dto.request.AddFoodComparisonListRequest;
import com.c0nnect.nutripick.domain.comparison_list.dto.request.CompareComparisonListRequest;
import com.c0nnect.nutripick.domain.comparison_list.dto.request.CreateComparisonListRequest;
import com.c0nnect.nutripick.domain.comparison_list.dto.request.SetComparisonListRequest;
import com.c0nnect.nutripick.domain.comparison_list.dto.response.*;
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
    private final GetComparisonListService getComparisonListService;
    private final GetComparisonDetailService getComparisonDetailService;
    private final DeleteComparisonListService deleteComparisonListService;
    private final AddFoodComparisonListService addFoodComparisonListService;
    private final DeleteComparisonListItemService deleteComparisonListItemService;
    private final SetComparisonListService setComparisonListService;
    private final CompareComparisonListService compareComparisonListService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @ApiResponse(responseCode = "201", description = "비교 목록 생성")
    public CreateComparisonListResponse createComparisonList(
            @CurrentUserId @Parameter(hidden = true) Long userId,
            @Valid @RequestBody CreateComparisonListRequest request){
        return createComparisonListService.createComparisonList(userId, request);
    }

    @GetMapping
    @ApiResponse(responseCode = "200", description = "비교 목록 전체 조회")
    public List<ComparisonListResponse> getComparisonLists(
            @CurrentUserId @Parameter(hidden = true) Long userId,
            @RequestParam(name = "order", required = false) String order){
        return getComparisonListService.getComparisonLists(userId, order);
    }

    @GetMapping("/{listId}")
    @ApiResponse(responseCode = "200", description = "비교 목록 상세 조회")
    public ComparisonDetailResponse getComparisonListDetail(
            @CurrentUserId @Parameter(hidden = true) Long userId,
            @PathVariable(name = "listId") Long listId){
        return getComparisonDetailService.getComparisonDetail(userId, listId);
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
    public void deleteComparisonList(
            @CurrentUserId @Parameter(hidden = true) Long userId,
            @PathVariable(name = "listId") Long listId){
        deleteComparisonListService.deleteComparisonList(userId, listId);
    }

    @PostMapping("/{listId}/foods")
    @ResponseStatus(HttpStatus.CREATED)
    @ApiResponse(responseCode = "201", description = "비교 목록에 식품 추가")
    public void addFoodComparisonList(
            @CurrentUserId @Parameter(hidden = true) Long userId,
            @PathVariable(name = "listId") Long listId,
            @Valid @RequestBody AddFoodComparisonListRequest request){
        addFoodComparisonListService.addFoodComparisonList(userId, listId, request);
    }

    @DeleteMapping("/{listId}/foods/{foodId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @ApiResponse(responseCode = "204", description = "비교 목록에서 식품 삭제")
    public void deleteComparisonListItem(
            @CurrentUserId @Parameter(hidden = true) Long userId,
            @PathVariable(name = "listId") Long listId,
            @PathVariable(name = "foodId") Long foodId){
        deleteComparisonListItemService.deleteComparisonListItem(userId, listId, foodId);
    }

    @PostMapping("/{listId}/compare")
    @ApiResponse(responseCode = "200", description = "비교 목록 영양성분 환산 완료")
    public CompareComparisonListResponse compareComparisonList(
            @CurrentUserId @Parameter(hidden = true) Long userId,
            @PathVariable(name = "listId") Long listId,
            @RequestBody CompareComparisonListRequest request){
        return compareComparisonListService.compareComparisonList(userId, listId, request);
    }
}
