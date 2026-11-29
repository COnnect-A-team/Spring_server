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

        @NotNull @Valid BasisRequest basis,

        @Size(max = 10) List< @NotNull @Valid NutrientRequest> nutrients
) {
        public record BasisRequest(
                BigDecimal value,
                @NotNull Unit unit
                ){}

        public record NutrientRequest(
                @NotNull NutrientCode nutrientCode,
                @NotNull NutrientSelection.Priority priority,
                @NotNull NutrientSelection.Direction direction
                ){}

}
