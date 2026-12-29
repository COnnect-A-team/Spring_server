package com.c0nnect.nutripick.domain.food;

import com.c0nnect.nutripick.domain.favorite.entity.Favorite;
import com.c0nnect.nutripick.domain.favorite.repository.FavoriteRepository;
import com.c0nnect.nutripick.domain.food.entity.Food;
import com.c0nnect.nutripick.domain.food.entity.FoodNutrition;
import com.c0nnect.nutripick.domain.food.repository.FoodNutritionRepository;
import com.c0nnect.nutripick.domain.food.repository.FoodRepository;
import com.c0nnect.nutripick.domain.user.entity.User;
import com.c0nnect.nutripick.domain.user.repository.UserRepository;
import com.c0nnect.nutripick.global.security.AccessTokenIssuer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.UUID;

import static org.hamcrest.Matchers.aMapWithSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class FoodDetailApiIntegrationTest {
    private static final String PATH = "/api/v1/foods/";

    @Autowired MockMvc mvc;
    @Autowired AccessTokenIssuer tokens;
    @Autowired UserRepository users;
    @Autowired FoodRepository foods;
    @Autowired FoodNutritionRepository nutrition;
    @Autowired FavoriteRepository favorites;

    @Test
    void returnsOriginalFoodInformationAndOnlyTheCurrentUsersFavoriteStatus() throws Exception {
        User owner = createUser();
        User other = createUser();
        Food food = foods.saveAndFlush(Food.createLocal("테스트 식품", "제조사", "식품 분류"));

        nutrition.saveAndFlush(FoodNutrition.createLocal(food, BigDecimal.valueOf(200), "mL", "1병",
                BigDecimal.valueOf(120), BigDecimal.valueOf(11), new BigDecimal("5.5"),
                BigDecimal.valueOf(4), BigDecimal.ZERO, BigDecimal.valueOf(300),
                BigDecimal.ONE, BigDecimal.ZERO, BigDecimal.valueOf(2), BigDecimal.valueOf(6), BigDecimal.valueOf(7)));
        favorites.saveAndFlush(Favorite.create(owner, food));

        mvc.perform(get(PATH + food.getId()).header(HttpHeaders.AUTHORIZATION, bearer(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.foodId").value(food.getId()))
                .andExpect(jsonPath("$.foodName").value("테스트 식품"))
                .andExpect(jsonPath("$.manufacturerName").value("제조사"))
                .andExpect(jsonPath("$.foodCategory").value("식품 분류"))
                .andExpect(jsonPath("$.imageUrl").value(nullValue()))
                .andExpect(jsonPath("$.nutrition.basis.value").value(200))
                .andExpect(jsonPath("$.nutrition.basis.unit").value("mL"))
                .andExpect(jsonPath("$.nutrition.basis.text").value("1병"))
                .andExpect(jsonPath("$.nutrition.energy").value(120))
                .andExpect(jsonPath("$.nutrition.carbohydrate").value(11))
                .andExpect(jsonPath("$.nutrition.protein").value(5.5))
                .andExpect(jsonPath("$.nutrition.fat").value(4))
                .andExpect(jsonPath("$.nutrition.sugar").value(0))
                .andExpect(jsonPath("$.nutrition.sodium").value(300))
                .andExpect(jsonPath("$.nutrition.saturatedFat").value(1))
                .andExpect(jsonPath("$.nutrition.transFat").value(0))
                .andExpect(jsonPath("$.nutrition.cholesterol").value(2))
                .andExpect(jsonPath("$.nutrition.calcium").value(6))
                .andExpect(jsonPath("$.nutrition.dietaryFiber").value(7))
                .andExpect(jsonPath("$.nutrition.dailyValuePct").value(aMapWithSize(9)))
                .andExpect(jsonPath("$.nutrition.dailyValuePct.energy").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.nutrition.dailyValuePct.carbohydrate").value(3.40))
                .andExpect(jsonPath("$.nutrition.dailyValuePct.protein").value(10.0))
                .andExpect(jsonPath("$.nutrition.dailyValuePct.fat").value(7.41))
                .andExpect(jsonPath("$.nutrition.dailyValuePct.sugar").value(0.0))
                .andExpect(jsonPath("$.nutrition.dailyValuePct.sodium").value(15.0))
                .andExpect(jsonPath("$.nutrition.dailyValuePct.saturatedFat").value(6.67))
                .andExpect(jsonPath("$.nutrition.dailyValuePct.transFat").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.nutrition.dailyValuePct.cholesterol").value(0.67))
                .andExpect(jsonPath("$.nutrition.dailyValuePct.calcium").value(0.86))
                .andExpect(jsonPath("$.nutrition.dailyValuePct.dietaryFiber").value(28.0))
                .andExpect(jsonPath("$.basis").doesNotExist())
                .andExpect(jsonPath("$.servingText").doesNotExist())
                .andExpect(jsonPath("$.nutrients").doesNotExist())
                .andExpect(jsonPath("$.missingStatus").doesNotExist())
                .andExpect(jsonPath("$.nutrition.missingStatus").value("NONE"))
                .andExpect(jsonPath("$.nutrition.normalizationStatus").value("AVAILABLE"))
                .andExpect(jsonPath("$.isFavorite").value(true));

        mvc.perform(get(PATH + food.getId()).header(HttpHeaders.AUTHORIZATION, bearer(other)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isFavorite").value(false));
    }

    @Test
    void calculatesPercentagesForOriginalServingWithoutNormalizingIt() throws Exception {
        User user = createUser();
        Food food = foods.saveAndFlush(Food.createLocal("개 단위 식품", "제조사", "식품"));
        nutrition.saveAndFlush(FoodNutrition.createLocal(food, BigDecimal.ONE, "개", "1개",
                null, null, null, null, null, BigDecimal.valueOf(2200),
                null, null, null, null, null));

        mvc.perform(get(PATH + food.getId()).header(HttpHeaders.AUTHORIZATION, bearer(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nutrition.basis.value").value(1))
                .andExpect(jsonPath("$.nutrition.basis.unit").value("개"))
                .andExpect(jsonPath("$.nutrition.sodium").value(2200))
                .andExpect(jsonPath("$.nutrition.dailyValuePct.sodium").value(110.0))
                .andExpect(jsonPath("$.nutrition.normalizationStatus").value("UNAVAILABLE"));
    }

    @Test
    void preservesMissingValuesAndActualZeros() throws Exception {
        User user = createUser();
        Food food = foods.saveAndFlush(Food.createLocal("일부 성분 누락 식품", null, "식품"));
        nutrition.saveAndFlush(FoodNutrition.createLocal(food, BigDecimal.valueOf(100), "g", null,
                null, null, BigDecimal.ZERO, null, null, null, null, null, null, null, null));

        mvc.perform(get(PATH + food.getId()).header(HttpHeaders.AUTHORIZATION, bearer(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.manufacturerName").value(nullValue()))
                .andExpect(jsonPath("$.nutrition.basis.text").value(nullValue()))
                .andExpect(jsonPath("$.nutrition.energy").value(nullValue()))
                .andExpect(jsonPath("$.nutrition.protein").value(0))
                .andExpect(jsonPath("$.nutrition.dailyValuePct.protein").value(0.0))
                .andExpect(jsonPath("$.nutrition.dailyValuePct.sodium").value(nullValue()))
                .andExpect(jsonPath("$.nutrition.missingStatus").value("PARTIAL"))
                .andExpect(jsonPath("$.nutrition.normalizationStatus").value("AVAILABLE"));
    }

    @Test
    void preservesOriginalBasisWhenAllNutrientsAreMissing() throws Exception {
        User user = createUser();
        Food food = foods.saveAndFlush(Food.createLocal("성분값 없는 식품", "제조사", "식품"));
        nutrition.saveAndFlush(FoodNutrition.createLocal(food, BigDecimal.valueOf(100), "g", "100g당",
                null, null, null, null, null, null, null, null, null, null, null));

        mvc.perform(get(PATH + food.getId()).header(HttpHeaders.AUTHORIZATION, bearer(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nutrition.basis.value").value(100))
                .andExpect(jsonPath("$.nutrition.basis.unit").value("g"))
                .andExpect(jsonPath("$.nutrition.basis.text").value("100g당"))
                .andExpect(jsonPath("$.nutrition.energy").value(nullValue()))
                .andExpect(jsonPath("$.nutrition.dailyValuePct.sodium").value(nullValue()))
                .andExpect(jsonPath("$.nutrition.missingStatus").value("ALL"))
                .andExpect(jsonPath("$.nutrition.normalizationStatus").value("UNAVAILABLE"));
    }

    @Test
    void returnsBasicInformationWhenNoNutritionRecordExists() throws Exception {
        User user = createUser();
        Food food = foods.saveAndFlush(Food.createLocal("영양정보 없는 식품", "제조사", "식품"));

        mvc.perform(get(PATH + food.getId()).header(HttpHeaders.AUTHORIZATION, bearer(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.foodId").value(food.getId()))
                .andExpect(jsonPath("$.nutrition.basis.value").value(nullValue()))
                .andExpect(jsonPath("$.nutrition.basis.unit").value(nullValue()))
                .andExpect(jsonPath("$.nutrition.basis.text").value(nullValue()))
                .andExpect(jsonPath("$.nutrition.energy").value(nullValue()))
                .andExpect(jsonPath("$.nutrition.protein").value(nullValue()))
                .andExpect(jsonPath("$.nutrition.dailyValuePct").value(aMapWithSize(9)))
                .andExpect(jsonPath("$.nutrition.dailyValuePct.energy").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.nutrition.dailyValuePct.transFat").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.nutrition.dailyValuePct.protein").value(nullValue()))
                .andExpect(jsonPath("$.nutrition.dailyValuePct.sodium").value(nullValue()))
                .andExpect(jsonPath("$.nutrition.missingStatus").value("ALL"))
                .andExpect(jsonPath("$.nutrition.normalizationStatus").value("UNAVAILABLE"))
                .andExpect(jsonPath("$.isFavorite").value(false));
    }

    @Test
    void returnsNullPercentagesWhenOriginalBasisIsMissingOrInvalid() throws Exception {
        User user = createUser();
        assertDailyValueUnavailable(user, null, "g");
        assertDailyValueUnavailable(user, BigDecimal.valueOf(100), null);
        assertDailyValueUnavailable(user, BigDecimal.valueOf(100), " ");
        assertDailyValueUnavailable(user, BigDecimal.ZERO, "g");
        assertDailyValueUnavailable(user, BigDecimal.valueOf(-1), "g");
    }

    private void assertDailyValueUnavailable(User user, BigDecimal basisValue, String basisUnit) throws Exception {
        Food food = foods.saveAndFlush(Food.createLocal("기준량 불명 식품", "제조사", "식품"));
        nutrition.saveAndFlush(FoodNutrition.createLocal(food, basisValue, basisUnit, null,
                null, null, BigDecimal.TEN, null, null, BigDecimal.valueOf(300),
                null, null, null, null, null));

        mvc.perform(get(PATH + food.getId()).header(HttpHeaders.AUTHORIZATION, bearer(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nutrition.protein").value(10))
                .andExpect(jsonPath("$.nutrition.sodium").value(300))
                .andExpect(jsonPath("$.nutrition.dailyValuePct.protein").value(nullValue()))
                .andExpect(jsonPath("$.nutrition.dailyValuePct.sodium").value(nullValue()))
                .andExpect(jsonPath("$.nutrition.missingStatus").value("PARTIAL"))
                .andExpect(jsonPath("$.nutrition.normalizationStatus").value("UNAVAILABLE"));
    }

    @Test
    void rejectsUnauthenticatedMissingAndInvalidFoodIds() throws Exception {
        User user = createUser();
        Food food = foods.saveAndFlush(Food.createLocal("인증 테스트 식품", "제조사", "식품"));

        mvc.perform(get(PATH + food.getId()))
                .andExpect(status().isUnauthorized());

        mvc.perform(get(PATH + Long.MAX_VALUE).header(HttpHeaders.AUTHORIZATION, bearer(user)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.details.fieldErrors[0].field").value("foodId"));

        for (String invalidId : new String[]{"0", "-1", "abc"}) {
            mvc.perform(get(PATH + invalidId).header(HttpHeaders.AUTHORIZATION, bearer(user)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
                    .andExpect(jsonPath("$.details.fieldErrors[0].field").value("foodId"));
        }
    }

    private User createUser() {
        User user = User.createLocal(UUID.randomUUID() + "@example.test", "hash", "테스트 사용자");
        user.verifyEmail();
        return users.saveAndFlush(user);
    }

    private String bearer(User user) {
        return "Bearer " + tokens.issue(user.getId());
    }
}
