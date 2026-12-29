package com.c0nnect.nutripick.domain.food.model;

import java.math.BigDecimal;
import java.math.RoundingMode;

public enum DailyValue {
    CARBOHYDRATE(324),
    PROTEIN(55),
    FAT(54),
    SUGAR(100),
    SODIUM(2000),
    SATURATED_FAT(15),
    CHOLESTEROL(300),
    CALCIUM(700),
    DIETARY_FIBER(25);

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private final BigDecimal referenceAmount;

    DailyValue(int referenceAmount) {
        this.referenceAmount = BigDecimal.valueOf(referenceAmount);
    }

    public BigDecimal percentage(BigDecimal amount) {
        if (amount == null || amount.signum() < 0) {
            return null;
        }
        return amount.multiply(HUNDRED).divide(referenceAmount, 2, RoundingMode.HALF_UP);
    }
}
