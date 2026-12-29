package com.c0nnect.nutripick.domain.food.model;

import com.c0nnect.nutripick.domain.food.entity.MissingStatus;

import java.math.BigDecimal;
import java.util.Arrays;

public enum FoodNormalizationStatus {
    AVAILABLE,
    UNAVAILABLE;

    public static FoodNormalizationStatus from(BigDecimal basisValue, String basisUnit, MissingStatus missingStatus) {
        if (basisValue == null || basisValue.signum() <= 0 || basisUnit == null
                || missingStatus == null || missingStatus == MissingStatus.ALL) {
            return UNAVAILABLE;
        }

        return Arrays.stream(Unit.values())
                .anyMatch(unit -> unit.name().equalsIgnoreCase(basisUnit.strip()))
                ? AVAILABLE : UNAVAILABLE;
    }
}
