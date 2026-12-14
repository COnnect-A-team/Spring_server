package com.c0nnect.nutripick.domain.comparison_list;

import com.c0nnect.nutripick.domain.comparison_list.entity.ComparisonList;
import com.c0nnect.nutripick.domain.comparison_list.entity.ListNutrient.ComparisonListNutrient;
import com.c0nnect.nutripick.domain.comparison_list.entity.ListNutrient.ComparisonListNutrientId;
import com.c0nnect.nutripick.domain.comparison_list.model.NutrientCode;
import com.c0nnect.nutripick.domain.comparison_list.repository.ComparisonListNutrientRepository;
import com.c0nnect.nutripick.domain.comparison_list.repository.ComparisonListRepository;
import com.c0nnect.nutripick.domain.food.model.Unit;
import com.c0nnect.nutripick.domain.user.entity.User;
import com.c0nnect.nutripick.domain.user.model.NutrientSelection;
import com.c0nnect.nutripick.domain.user.model.NutrientSelection.Direction;
import com.c0nnect.nutripick.domain.user.model.NutrientSelection.Priority;
import com.c0nnect.nutripick.domain.user.repository.UserRepository;
import com.c0nnect.nutripick.global.security.AccessTokenIssuer;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create",
        "spring.jpa.defer-datasource-initialization=true",
        "spring.sql.init.mode=always",
        "spring.sql.init.platform=postgresql"
})
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class ComparisonListApiIntegrationTest {
    private static final String PATH = "/api/v1/comparison-lists";
    private static final String PROTEIN = """
            {"nutrientCode":"protein","priority":"LOW","direction":"HIGHER"}
            """;
    private static final String SUGAR = """
            {"nutrientCode":"sugar","priority":"HIGH","direction":"LOWER"}
            """;
    private static final String NAMED_REQUEST = """
            {"listName":"아침 비교","basis":{"value":1.2349,"unit":"mL"},"nutrients":[%s,%s]}
            """.formatted(PROTEIN, SUGAR);

    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16");

    @DynamicPropertySource
    static void configureDataSource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.datasource.driver-class-name", postgres::getDriverClassName);
    }

    @Autowired MockMvc mvc;
    @Autowired AccessTokenIssuer tokens;
    @Autowired UserRepository users;
    @Autowired ComparisonListRepository comparisonLists;
    @Autowired ComparisonListNutrientRepository comparisonNutrients;
    @Autowired JdbcTemplate jdbcTemplate;

    private User owner;

    @BeforeEach
    void createAccount() {
        owner = User.createLocal(UUID.randomUUID() + "@example.test", "test-hash", "테스트 사용자");
        owner.verifyEmail();
        owner = users.saveAndFlush(owner);
    }

    @Test
    void createsNamedListWithTruncatedBasisAndSavesSelectedNutrientsInOrder() throws Exception {
        ResultActions response = create(NAMED_REQUEST);

        expectCreatedList(response, "아침 비교", new BigDecimal("1.234"), Unit.mL);
    }

    @Test
    void acceptsTenthListAndRejectsEleventhForTheSameUser() throws Exception {
        saveExistingLists(9);
        User otherUser = users.saveAndFlush(
                User.createLocal(UUID.randomUUID() + "@example.test", "test-hash", "다른 사용자"));
        comparisonLists.saveAndFlush(ComparisonList.createLocal(otherUser, "다른 사용자의 목록", null, Unit.g));

        create(NAMED_REQUEST).andExpect(status().isOk());
        create(NAMED_REQUEST.replace("아침 비교", "열한 번째 목록"))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.code").value("COMPARISON_LIST_LIMIT_EXCEEDED"));

        assertEquals(10, comparisonLists.findAllByUser_IdOrderByUpdatedAtDesc(owner.getId()).size());
    }

    @Test
    void concurrentRequestsCanFillOnlyOneRemainingListSlot() throws Exception {
        saveExistingLists(9);
        CyclicBarrier start = new CyclicBarrier(2);

        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> concurrentCreate(start, "아침 비교"));
            var second = executor.submit(() -> concurrentCreate(start, "저녁 비교"));

            assertThat(List.of(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(200, 422);
        }

        assertEquals(10, comparisonLists.findAllByUser_IdOrderByUpdatedAtDesc(owner.getId()).size());
    }

    @Test
    void choosesUnusedNamesAndCopiesOnboardingWhenNutrientsAreOmittedOrEmpty() throws Exception {
        owner.updateOnboarding(owner.getName(), true, List.of(
                new NutrientSelection(NutrientCode.SUGAR, Priority.HIGH, Direction.LOWER, 2),
                new NutrientSelection(NutrientCode.PROTEIN, Priority.LOW, Direction.HIGHER, 1)
        ));
        users.saveAndFlush(owner);
        comparisonLists.saveAndFlush(ComparisonList.createLocal(owner, "비교목록 1", null, Unit.g));

        expectCreatedList(create("""
                {"basis":{"unit":"g"}}
                """), "비교 목록 2", new BigDecimal("100.000"), Unit.g);
        expectCreatedList(create("""
                {"listName":"  ","basis":{"value":null,"unit":"g"},"nutrients":[]}
                """), "비교 목록 3", new BigDecimal("100.000"), Unit.g);
    }

    @Test
    void rejectsRequestsWithoutAuthentication() throws Exception {
        mvc.perform(request(NAMED_REQUEST))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void rejectsDuplicateNameIgnoringCaseAndWhitespace() throws Exception {
        comparisonLists.saveAndFlush(ComparisonList.createLocal(owner, "Protein 간식", null, Unit.g));

        create(NAMED_REQUEST.replace("아침 비교", "protein간식"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_RESOURCE"))
                .andExpect(jsonPath("$.details.fieldErrors[0].field").value("listName"));
        assertEquals(1, comparisonLists.findAllByUser_IdOrderByUpdatedAtDesc(owner.getId()).size());
    }

    @Test
    void rejectsOmittedNutrientsWhenOnboardingPreferencesAreMissing() throws Exception {
        create("""
                {"basis":{"unit":"g"}}
                """)
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.code").value("UNPROCESSABLE_ENTITY"))
                .andExpect(jsonPath("$.details.reason").value("ONBOARDING_NUTRIENTS_REQUIRED"));
        assertTrue(comparisonLists.findAllByUser_IdOrderByUpdatedAtDesc(owner.getId()).isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-10", "0.0004", "0.0005", "10000000"})
    void rejectsBasisOutsideTheStorableRange(String value) throws Exception {
        expectInvalidRequest(NAMED_REQUEST.replace("1.2349", value), "basis.value");
    }

    @ParameterizedTest
    @MethodSource("invalidRequests")
    void rejectsInvalidRequestFields(String body, String field) throws Exception {
        expectInvalidRequest(body, field);
    }

    static Stream<Arguments> invalidRequests() {
        return Stream.of(
                Arguments.of(NAMED_REQUEST.replace("\"mL\"", "null"), "basis.unit"),
                Arguments.of(NAMED_REQUEST.replace("\"mL\"", "\"kg\""), "basis.unit"),
                Arguments.of(NAMED_REQUEST.replace("아침 비교", "가".repeat(101)), "listName"),
                Arguments.of(NAMED_REQUEST.replace("\"sugar\"", "\"unknown\""), "nutrients[1].nutrientCode"),
                Arguments.of(NAMED_REQUEST.replace("\"sugar\"", "\"PROTEIN\""), "nutrients")
        );
    }

    @Test
    void rollsBackListAndNutrientsWhenNutrientInsertFails() throws Exception {
        long originalNutrientCount = comparisonNutrients.count();
        jdbcTemplate.execute("""
                ALTER TABLE comparison_list_nutrients ADD CONSTRAINT test_reject_sugar
                CHECK (nutrient_code <> 'sugar') NOT VALID
                """);
        try {
            create(NAMED_REQUEST)
                    .andExpect(status().isInternalServerError())
                    .andExpect(jsonPath("$.code").value("INTERNAL_SERVER_ERROR"));

            assertTrue(comparisonLists.findAllByUser_IdOrderByUpdatedAtDesc(owner.getId()).isEmpty());
            assertEquals(originalNutrientCount, comparisonNutrients.count());
        } finally {
            jdbcTemplate.execute("ALTER TABLE comparison_list_nutrients DROP CONSTRAINT test_reject_sugar");
        }
    }

    private void saveExistingLists(int count) {
        comparisonLists.saveAllAndFlush(IntStream.rangeClosed(1, count)
                .mapToObj(number -> ComparisonList.createLocal(owner, "기존 목록 " + number, null, Unit.g))
                .toList());
    }

    private int concurrentCreate(CyclicBarrier start, String name) throws Exception {
        start.await(10, TimeUnit.SECONDS);
        ResultActions result = create(NAMED_REQUEST.replace("아침 비교", name));
        int status = result.andReturn().getResponse().getStatus();
        if (status == 422) {
            result.andExpect(jsonPath("$.code").value("COMPARISON_LIST_LIMIT_EXCEEDED"));
        }
        return status;
    }

    private void expectCreatedList(ResultActions response, String name, BigDecimal basis, Unit unit) throws Exception {
        response.andExpect(status().isOk());

        ComparisonList saved = comparisonLists.findAllByUser_IdOrderByUpdatedAtDesc(owner.getId()).stream()
                .filter(list -> list.getListName().equals(name))
                .findFirst()
                .orElseThrow();
        assertEquals(basis, saved.getBasisValue());
        assertEquals(unit, saved.getBasisUnit());
        List<ComparisonListNutrient> nutrients =
                comparisonNutrients.findByComparisonList_IdOrderByDisplayOrder(saved.getId());
        assertEquals(List.of(
                new ComparisonListNutrientId(saved.getId(), NutrientCode.PROTEIN),
                new ComparisonListNutrientId(saved.getId(), NutrientCode.SUGAR)
        ), nutrients.stream().map(ComparisonListNutrient::getId).toList());
        assertEquals(List.of(Priority.LOW, Priority.HIGH),
                nutrients.stream().map(ComparisonListNutrient::getPriority).toList());
        assertEquals(List.of(Direction.HIGHER, Direction.LOWER),
                nutrients.stream().map(ComparisonListNutrient::getDirection).toList());

        response.andExpect(jsonPath("$.listId").value(saved.getId()))
                .andExpect(jsonPath("$.listName").value(name))
                .andExpect(jsonPath("$.basis.value").value(basis.doubleValue()))
                .andExpect(jsonPath("$.basis.unit").value(unit.name()))
                .andExpect(jsonPath("$.nutrients.length()").value(2))
                .andExpect(jsonPath("$.nutrients[0].nutrientCode").value("protein"))
                .andExpect(jsonPath("$.nutrients[0].priority").value("LOW"))
                .andExpect(jsonPath("$.nutrients[0].direction").value("HIGHER"))
                .andExpect(jsonPath("$.nutrients[1].nutrientCode").value("sugar"))
                .andExpect(jsonPath("$.nutrients[1].priority").value("HIGH"))
                .andExpect(jsonPath("$.nutrients[1].direction").value("LOWER"));
    }

    private void expectInvalidRequest(String body, String field) throws Exception {
        create(body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
                .andExpect(jsonPath("$.details.fieldErrors[0].field").value(field));
        assertTrue(comparisonLists.findAllByUser_IdOrderByUpdatedAtDesc(owner.getId()).isEmpty());
    }

    private ResultActions create(String body) throws Exception {
        return mvc.perform(request(body).header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.issue(owner.getId())));
    }

    private static MockHttpServletRequestBuilder request(String body) {
        return post(PATH).contentType(MediaType.APPLICATION_JSON).content(body);
    }
}
