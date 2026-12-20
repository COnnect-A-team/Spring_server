package com.c0nnect.nutripick.domain.comparison_list.dto.response;

import com.c0nnect.nutripick.domain.comparison_list.model.NutrientCode;
import com.c0nnect.nutripick.domain.user.model.NutrientSelection;

public record NutrientResponse(
        NutrientCode nutrientCode,
        NutrientSelection.Priority priority,
        NutrientSelection.Direction direction
){}

