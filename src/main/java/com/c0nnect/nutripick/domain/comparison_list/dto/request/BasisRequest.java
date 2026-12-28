package com.c0nnect.nutripick.domain.comparison_list.dto.request;

import com.c0nnect.nutripick.domain.food.model.Unit;

import java.math.BigDecimal;

public record BasisRequest(
        BigDecimal value,
        Unit unit
) {}
