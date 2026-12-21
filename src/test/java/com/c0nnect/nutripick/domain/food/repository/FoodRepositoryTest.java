package com.c0nnect.nutripick.domain.food.repository;

import com.c0nnect.nutripick.domain.food.entity.Food;
import com.c0nnect.nutripick.domain.food.entity.FoodNutrition;
import com.c0nnect.nutripick.domain.food.entity.MissingStatus;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@Transactional
class FoodRepositoryTest {

    @Autowired
    private FoodRepository foodRepository;

    @Autowired
    private FoodNutritionRepository foodNutritionRepository;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private DataSource dataSource;

    @Test
    void savesFoodAndFindsItByGeneratedId() {
        Food food = Food.createLocal("테스트 식품", "테스트 제조사", "가공식품");

        Food savedFood = foodRepository.saveAndFlush(food);

        assertNotNull(savedFood.getId());

        entityManager.clear();
        Food foundFood = foodRepository.findById(savedFood.getId()).orElseThrow();

        assertEquals("테스트 식품", foundFood.getFoodName());
        assertEquals("테스트 제조사", foundFood.getManufacturerName());
        assertEquals("가공식품", foundFood.getFoodCategory());
        assertNotNull(foundFood.getCreatedAt());
        assertNotNull(foundFood.getUpdatedAt());
    }

    @Test
    void savesNutritionLinkedToFoodAndFindsItByFoodId() {
        Food savedFood = foodRepository.saveAndFlush(
                Food.createLocal("영양정보 테스트 식품", "테스트 제조사", "가공식품")
        );

        FoodNutrition nutrition = FoodNutrition.createLocal(
                savedFood,
                new BigDecimal("100.000"),
                "g",
                "100g당",
                new BigDecimal("250.000"),
                new BigDecimal("30.000"),
                new BigDecimal("12.500"),
                new BigDecimal("8.000"),
                new BigDecimal("4.000"),
                new BigDecimal("500.000"),
                new BigDecimal("2.000"),
                new BigDecimal("0.000"),
                new BigDecimal("10.000"),
                new BigDecimal("100.000"),
                new BigDecimal("3.000")
        );

        foodNutritionRepository.saveAndFlush(nutrition);
        entityManager.clear();

        FoodNutrition foundNutrition = foodNutritionRepository.findById(savedFood.getId()).orElseThrow();

        assertEquals(savedFood.getId(), foundNutrition.getFoodId());
        assertEquals(savedFood.getId(), foundNutrition.getFood().getId());
        assertEquals(new BigDecimal("100.000"), foundNutrition.getBasisValue());
        assertEquals(new BigDecimal("12.500"), foundNutrition.getProtein());
        assertEquals(MissingStatus.NONE, foundNutrition.getMissingStatus());
        assertNotNull(foundNutrition.getCreatedAt());
        assertNotNull(foundNutrition.getUpdatedAt());
        assertTrue(foodNutritionRepository.existsById(savedFood.getId()));
    }

    @Test
    void marksNutritionPartialWhenSomeNutrientValuesAreMissing() {
        Food savedFood = foodRepository.saveAndFlush(
                Food.createLocal("부분 누락 테스트 식품", "테스트 제조사", "가공식품")
        );
        FoodNutrition nutrition = createNutrition(savedFood, new BigDecimal("100.000"), "g", null);

        foodNutritionRepository.saveAndFlush(nutrition);
        entityManager.clear();

        FoodNutrition foundNutrition = foodNutritionRepository.findById(savedFood.getId()).orElseThrow();

        assertEquals(MissingStatus.PARTIAL, foundNutrition.getMissingStatus());
        assertNull(foundNutrition.getCarbohydrate());
        assertEquals("g", foundNutrition.getBasisUnit());
    }

    @Test
    void marksNutritionAllWhenEveryNutrientValueIsMissing() {
        Food savedFood = foodRepository.saveAndFlush(
                Food.createLocal("전체 누락 테스트 식품", "테스트 제조사", "가공식품")
        );
        FoodNutrition nutrition = FoodNutrition.createLocal(
                savedFood, new BigDecimal("1.000"), "개", "1개당",
                null, null, null, null, null, null, null, null, null, null, null
        );
        foodNutritionRepository.saveAndFlush(nutrition);
        entityManager.clear();

        FoodNutrition foundNutrition = foodNutritionRepository.findById(savedFood.getId()).orElseThrow();

        assertEquals(MissingStatus.ALL, foundNutrition.getMissingStatus());
        assertNull(foundNutrition.getEnergy());
        assertEquals("개", foundNutrition.getBasisUnit());
    }

    @Test
    void preservesOriginalUnitWithoutAssumingConversionToGrams() {
        Food savedFood = foodRepository.saveAndFlush(
                Food.createLocal("개당 영양정보 테스트 식품", "테스트 제조사", "가공식품")
        );
        FoodNutrition nutrition = createNutrition(
                savedFood, new BigDecimal("1.000"), "개", new BigDecimal("30.000")
        );
        foodNutritionRepository.saveAndFlush(nutrition);
        entityManager.clear();

        FoodNutrition foundNutrition = foodNutritionRepository.findById(savedFood.getId()).orElseThrow();

        assertEquals(new BigDecimal("1.000"), foundNutrition.getBasisValue());
        assertEquals("개", foundNutrition.getBasisUnit());
        assertEquals(new BigDecimal("30.000"), foundNutrition.getCarbohydrate());
        assertEquals(MissingStatus.NONE, foundNutrition.getMissingStatus());
    }

    @Test
    void generatedFoodNutritionTableHasNoNormalizationColumns() throws SQLException {
        Set<String> columns = new HashSet<>();
        try (Connection connection = dataSource.getConnection();
             ResultSet result = connection.getMetaData().getColumns(null, null, "FOOD_NUTRITION", "%")) {
            while (result.next()) {
                columns.add(result.getString("COLUMN_NAME").toUpperCase(Locale.ROOT));
            }
        }

        assertTrue(columns.contains("BASIS_VALUE"));
        assertTrue(columns.contains("MISSING_STATUS"));
        assertFalse(columns.contains("NORMALIZATION_STATUS"));
        assertFalse(columns.contains("NORMALIZED_BASIS_VALUE"));
        assertFalse(columns.contains("NORMALIZED_BASIS_UNIT"));
    }

    private FoodNutrition createNutrition(
            Food food, BigDecimal basisValue, String basisUnit, BigDecimal carbohydrate
    ) {
        return FoodNutrition.createLocal(
                food,
                basisValue,
                basisUnit,
                basisValue.toPlainString() + basisUnit + "당",
                new BigDecimal("250.000"),
                carbohydrate,
                new BigDecimal("12.500"),
                new BigDecimal("8.000"),
                new BigDecimal("4.000"),
                new BigDecimal("500.000"),
                new BigDecimal("2.000"),
                new BigDecimal("0.000"),
                new BigDecimal("10.000"),
                new BigDecimal("100.000"),
                new BigDecimal("3.000")
        );
    }
}
