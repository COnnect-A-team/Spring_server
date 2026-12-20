package com.c0nnect.nutripick.domain.comparison_list.dto.request;

import com.c0nnect.nutripick.domain.comparison_list.dto.request.CreateComparisonListRequest.NutrientRequest;
import com.c0nnect.nutripick.domain.food.model.Unit;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;

public record SetComparisonListRequest(
        String listName,
        BasisRequest basis,
        @Size(max = 10, message = "관심 영양소는 최대 10개까지 설정할 수 있습니다.")
        List<@NotNull @Valid NutrientRequest> nutrients
) {
    public record BasisRequest(
            BigDecimal value,
            Unit unit
    ){}
}
