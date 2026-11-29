package com.c0nnect.nutripick.domain.comparison_list.dto.reqeust;

import com.c0nnect.nutripick.domain.comparison_list.model.NutrientCode;
import com.c0nnect.nutripick.domain.food.model.Unit;
import com.c0nnect.nutripick.domain.user.model.NutrientSelection;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;

public record CreateComparisonListRequest(
        String listName,

        @NotNull(message = "비교 기준량 정보를 선택해주세요.") @Valid BasisRequest basis,

        @Size(max = 10, message = "그룹 관심 영양소는 최대 10개까지 설정할 수 있습니다.")
        List< @NotNull(message = "그룹 관심 영양소 정보는 비워둘 수 없습니다.") @Valid NutrientRequest> nutrients
) {
        public record BasisRequest(
                BigDecimal value,
                @NotNull(message = "비교 기준량 단위를 선택해주세요.") Unit unit
                ){}

        public record NutrientRequest(
                @NotNull(message = "영양성분 코드를 선택해주세요.") NutrientCode nutrientCode,
                @NotNull(message = "영양성분 중요도를 선택해주세요.") NutrientSelection.Priority priority,
                @NotNull(message = "영양성분 선호 방향을 선택해주세요.") NutrientSelection.Direction direction
                ){}

}
