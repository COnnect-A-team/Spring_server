package com.c0nnect.nutripick.domain.food.model;

import java.math.BigDecimal;

public record BasisResponse(
        BigDecimal value,
        Unit unit
){}
