package com.c0nnect.nutripick.domain.comparison_list.dto.response;

import com.c0nnect.nutripick.domain.food.model.Unit;

import java.math.BigDecimal;

public record BasisResponse(
        BigDecimal value,
        Unit unit
){}
