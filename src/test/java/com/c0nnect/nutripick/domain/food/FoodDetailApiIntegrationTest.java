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

        nutrition.saveAndFlush(FoodNutrition.createLocal(food, BigDecimal.ONE, "개", "1개",
                BigDecimal.valueOf(120), BigDecimal.valueOf(11), BigDecimal.valueOf(3),
                BigDecimal.valueOf(4), BigDecimal.ZERO, BigDecimal.valueOf(5),
                BigDecimal.ONE, BigDecimal.ZERO, BigDecimal.valueOf(2), BigDecimal.valueOf(6), BigDecimal.valueOf(7)));
        favorites.saveAndFlush(Favorite.create(owner, food));

        mvc.perform(get(PATH + food.getId()).header(HttpHeaders.AUTHORIZATION, bearer(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.foodId").value(food.getId()))
                .andExpect(jsonPath("$.foodName").value("테스트 식품"))
                .andExpect(jsonPath("$.manufacturerName").value("제조사"))
                .andExpect(jsonPath("$.foodCategory").value("식품 분류"))
                .andExpect(jsonPath("$.imageUrl").value(nullValue()))
                .andExpect(jsonPath("$.basis.value").value(1))
                .andExpect(jsonPath("$.basis.unit").value("개"))
                .andExpect(jsonPath("$.servingText").value("1개"))
                .andExpect(jsonPath("$.nutrients.energy").value(120))
                .andExpect(jsonPath("$.nutrients.carbohydrate").value(11))
                .andExpect(jsonPath("$.nutrients.protein").value(3))
                .andExpect(jsonPath("$.nutrients.fat").value(4))
                .andExpect(jsonPath("$.nutrients.sugar").value(0))
                .andExpect(jsonPath("$.nutrients.sodium").value(5))
                .andExpect(jsonPath("$.nutrients.saturatedFat").value(1))
                .andExpect(jsonPath("$.nutrients.transFat").value(0))
                .andExpect(jsonPath("$.nutrients.cholesterol").value(2))
                .andExpect(jsonPath("$.nutrients.calcium").value(6))
                .andExpect(jsonPath("$.nutrients.dietaryFiber").value(7))
                .andExpect(jsonPath("$.missingStatus").value("NONE"))
                .andExpect(jsonPath("$.isFavorite").value(true));

        mvc.perform(get(PATH + food.getId()).header(HttpHeaders.AUTHORIZATION, bearer(other)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isFavorite").value(false));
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
                .andExpect(jsonPath("$.servingText").value(nullValue()))
                .andExpect(jsonPath("$.nutrients.energy").value(nullValue()))
                .andExpect(jsonPath("$.nutrients.protein").value(0))
                .andExpect(jsonPath("$.missingStatus").value("PARTIAL"));
    }

    @Test
    void preservesOriginalBasisWhenAllNutrientsAreMissing() throws Exception {
        User user = createUser();
        Food food = foods.saveAndFlush(Food.createLocal("성분값 없는 식품", "제조사", "식품"));
        nutrition.saveAndFlush(FoodNutrition.createLocal(food, BigDecimal.ONE, "개", "1개",
                null, null, null, null, null, null, null, null, null, null, null));

        mvc.perform(get(PATH + food.getId()).header(HttpHeaders.AUTHORIZATION, bearer(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.basis.value").value(1))
                .andExpect(jsonPath("$.basis.unit").value("개"))
                .andExpect(jsonPath("$.servingText").value("1개"))
                .andExpect(jsonPath("$.nutrients.energy").value(nullValue()))
                .andExpect(jsonPath("$.missingStatus").value("ALL"));
    }

    @Test
    void returnsBasicInformationWhenNoNutritionRecordExists() throws Exception {
        User user = createUser();
        Food food = foods.saveAndFlush(Food.createLocal("영양정보 없는 식품", "제조사", "식품"));

        mvc.perform(get(PATH + food.getId()).header(HttpHeaders.AUTHORIZATION, bearer(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.foodId").value(food.getId()))
                .andExpect(jsonPath("$.basis.value").value(nullValue()))
                .andExpect(jsonPath("$.basis.unit").value(nullValue()))
                .andExpect(jsonPath("$.servingText").value(nullValue()))
                .andExpect(jsonPath("$.nutrients.energy").value(nullValue()))
                .andExpect(jsonPath("$.nutrients.protein").value(nullValue()))
                .andExpect(jsonPath("$.missingStatus").value("ALL"))
                .andExpect(jsonPath("$.isFavorite").value(false));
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
