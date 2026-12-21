package com.c0nnect.nutripick.domain.favorite;

import com.c0nnect.nutripick.domain.food.entity.Food;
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
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class FavoriteApiIntegrationTest {

    private static final String PATH = "/api/v1/favorites";

    @Autowired MockMvc mvc;
    @Autowired AccessTokenIssuer tokens;
    @Autowired UserRepository users;
    @Autowired FoodRepository foods;

    @Test
    void addsListsAndDeletesOnlyTheAuthenticatedUsersFavorites() throws Exception {
        User owner = createUser();
        User other = createUser();
        Food first = foods.saveAndFlush(Food.createLocal("첫 번째 식품", "제조사", "식품"));
        Food second = foods.saveAndFlush(Food.createLocal("두 번째 식품", "제조사", "식품"));

        mvc.perform(get(PATH)).andExpect(status().isUnauthorized());

        mvc.perform(post(PATH + "/" + first.getId()).header(HttpHeaders.AUTHORIZATION, bearer(owner)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.userId").value(owner.getId()))
                .andExpect(jsonPath("$.foodId").value(first.getId()))
                .andExpect(jsonPath("$.createdAt").isNotEmpty());

        mvc.perform(post(PATH + "/" + first.getId()).header(HttpHeaders.AUTHORIZATION, bearer(owner)))
                .andExpect(status().isConflict());

        mvc.perform(post(PATH + "/" + second.getId()).header(HttpHeaders.AUTHORIZATION, bearer(owner)))
                .andExpect(status().isCreated());

        mvc.perform(get(PATH).param("page", "0").param("size", "1")
                        .header(HttpHeaders.AUTHORIZATION, bearer(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].foodId").value(second.getId()));

        mvc.perform(get(PATH).header(HttpHeaders.AUTHORIZATION, bearer(other)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        mvc.perform(delete(PATH + "/" + first.getId()).header(HttpHeaders.AUTHORIZATION, bearer(other)))
                .andExpect(status().isNotFound());

        mvc.perform(delete(PATH + "/" + first.getId()).header(HttpHeaders.AUTHORIZATION, bearer(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        mvc.perform(delete(PATH + "/" + first.getId()).header(HttpHeaders.AUTHORIZATION, bearer(owner)))
                .andExpect(status().isNotFound());

        mvc.perform(post(PATH + "/" + Long.MAX_VALUE).header(HttpHeaders.AUTHORIZATION, bearer(owner)))
                .andExpect(status().isNotFound());

        mvc.perform(get(PATH).param("size", "0").header(HttpHeaders.AUTHORIZATION, bearer(owner)))
                .andExpect(status().isBadRequest());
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
