package com.c0nnect.nutripick.domain.comparison_list.model;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

import java.util.Locale;

public enum NutrientCode {
    CARBOHYDRATE,
    PROTEIN,
    FAT,
    SUGAR,
    SODIUM,
    SATURATED_FAT,
    TRANS_FAT,
    CHOLESTEROL,
    CALCIUM,
    DIETARY_FIBER;

    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static NutrientCode fromCode(String code) {
        return NutrientCode.valueOf(code.strip().toUpperCase(Locale.ROOT));
    }

    @JsonValue
    public String code() {
        return name().toLowerCase(Locale.ROOT);
    }
}
