package com.c0nnect.nutripick.domain.comparison_list.dto.response;

import java.util.List;

public record CreateComparisonListResponse(
        Long listId,
        String listName,
        BasisResponse basis,
        List<NutrientResponse> nutrients
) {}
