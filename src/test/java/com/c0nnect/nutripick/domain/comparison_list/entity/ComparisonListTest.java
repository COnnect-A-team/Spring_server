package com.c0nnect.nutripick.domain.comparison_list.entity;

import com.c0nnect.nutripick.domain.food.model.Unit;
import com.c0nnect.nutripick.domain.user.entity.User;
import com.c0nnect.nutripick.global.error.CustomException;
import com.c0nnect.nutripick.global.error.ErrorCode;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ComparisonListTest {
    private final ComparisonList list = ComparisonList.createLocal(
            User.createLocal("owner@example.test", "test-hash", "테스트 사용자"),
            "아침 비교", new BigDecimal("200"), Unit.g
    );

    @Test
    void changingOnlyTheNameRetainsTheBasis() {
        list.setComparisonList("새 이름", null, null);

        assertEquals("새 이름", list.getListName());
        assertEquals(new BigDecimal("200.000"), list.getBasisValue());
        assertEquals(Unit.g, list.getBasisUnit());
    }

    @Test
    void changingTheBasisStoresTheTruncatedValue() {
        list.setComparisonList(null, new BigDecimal("1.2349"), Unit.mL);

        assertEquals(new BigDecimal("1.234"), list.getBasisValue());
        assertEquals(Unit.mL, list.getBasisUnit());
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-10", "0.0004", "10000000"})
    void invalidBasisDoesNotChangeTheList(String value) {
        CustomException error = assertThrows(CustomException.class,
                () -> list.setComparisonList("새 이름", new BigDecimal(value), Unit.mL));

        assertEquals(ErrorCode.INVALID_REQUEST, error.getErrorCode());
        assertEquals("아침 비교", list.getListName());
        assertEquals(new BigDecimal("200.000"), list.getBasisValue());
        assertEquals(Unit.g, list.getBasisUnit());
    }
}
