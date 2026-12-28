package com.c0nnect.nutripick.domain.comparison_list.model;

import com.c0nnect.nutripick.global.error.CustomException;
import com.c0nnect.nutripick.global.error.ErrorCode;

import java.math.BigDecimal;
import java.math.RoundingMode;

public final class ComparisonBasisValue {
    private ComparisonBasisValue() {}

    public static BigDecimal normalize(BigDecimal value) {
        if (value == null) {
            throw CustomException.forField(
                    ErrorCode.INVALID_REQUEST, "basis.value", "비교 기준량을 입력해야 합니다."
            );
        }

        BigDecimal normalized = value.setScale(3, RoundingMode.DOWN);
        if (normalized.precision() > 10) {
            throw CustomException.forField(
                    ErrorCode.INVALID_REQUEST, "basis.value", "비교 기준량은 9,999,999.999 이하여야 합니다."
            );
        }
        if (normalized.signum() <= 0) {
            throw CustomException.forField(
                    ErrorCode.INVALID_REQUEST, "basis.value", "비교 기준량은 0보다 커야 합니다."
            );
        }
        return normalized;
    }
}
