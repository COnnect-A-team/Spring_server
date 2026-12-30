package com.c0nnect.nutripick.domain.comparison_list;

import com.c0nnect.nutripick.domain.comparison_list.dto.request.BasisRequest;
import com.c0nnect.nutripick.domain.comparison_list.dto.request.CompareComparisonListRequest;
import com.c0nnect.nutripick.domain.comparison_list.dto.response.CompareComparisonListResponse.NormalizationStatus;
import com.c0nnect.nutripick.domain.comparison_list.entity.ComparisonList;
import com.c0nnect.nutripick.domain.comparison_list.entity.ComparisonListItem;
import com.c0nnect.nutripick.domain.comparison_list.entity.ComparisonListNutrient;
import com.c0nnect.nutripick.domain.comparison_list.entity.ComparisonListNutrientId;
import com.c0nnect.nutripick.domain.comparison_list.repository.ComparisonListItemRepository;
import com.c0nnect.nutripick.domain.comparison_list.repository.ComparisonListNutrientRepository;
import com.c0nnect.nutripick.domain.comparison_list.repository.ComparisonListRepository;
import com.c0nnect.nutripick.domain.comparison_list.service.CompareComparisonListService;
import com.c0nnect.nutripick.domain.comparison_list.service.GetComparisonDetailService;
import com.c0nnect.nutripick.domain.comparison_list.service.GetComparisonListService;
import com.c0nnect.nutripick.domain.food.entity.Food;
import com.c0nnect.nutripick.domain.food.entity.FoodNutrition;
import com.c0nnect.nutripick.domain.food.entity.MissingStatus;
import com.c0nnect.nutripick.domain.food.model.NutrientCode;
import com.c0nnect.nutripick.domain.food.model.Unit;
import com.c0nnect.nutripick.domain.food.repository.FoodNutritionRepository;
import com.c0nnect.nutripick.domain.food.repository.FoodRepository;
import com.c0nnect.nutripick.domain.user.entity.User;
import com.c0nnect.nutripick.domain.user.model.NutrientSelection.Direction;
import com.c0nnect.nutripick.domain.user.model.NutrientSelection.Priority;
import com.c0nnect.nutripick.domain.user.model.NutrientSelection;
import com.c0nnect.nutripick.domain.user.repository.UserRepository;
import com.c0nnect.nutripick.global.security.AccessTokenIssuer;
import jakarta.persistence.EntityManagerFactory;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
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
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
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
    @Autowired ComparisonListItemRepository comparisonItems;
    @Autowired ComparisonListNutrientRepository comparisonNutrients;
    @Autowired FoodRepository foods;
    @Autowired FoodNutritionRepository foodNutrition;
    @Autowired JdbcTemplate jdbcTemplate;
    @Autowired EntityManagerFactory entityManagerFactory;
    @Autowired GetComparisonDetailService detailService;
    @Autowired GetComparisonListService listService;
    @Autowired CompareComparisonListService compareService;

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

        create(NAMED_REQUEST).andExpect(status().isCreated());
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
                    .containsExactlyInAnyOrder(201, 422);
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

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"asc", "desc"})
    void listsOnlyTheOwnersListsInTheRequestedUpdateOrder(String order) throws Exception {
        ComparisonList older = comparisonLists.saveAndFlush(ComparisonList.createLocal(owner, "아침 비교", null, Unit.g));
        ComparisonList newer = comparisonLists.saveAndFlush(ComparisonList.createLocal(owner, "저녁 비교", null, Unit.g));
        jdbcTemplate.update("UPDATE comparison_lists SET updated_at = ? WHERE id = ?",
                OffsetDateTime.parse("2026-01-01T00:00:00Z"), older.getId());
        jdbcTemplate.update("UPDATE comparison_lists SET updated_at = ? WHERE id = ?",
                OffsetDateTime.parse("2026-01-02T00:00:00Z"), newer.getId());
        comparisonLists.saveAndFlush(ComparisonList.createLocal(saveOtherUser(), "다른 사용자의 목록", null, Unit.g));
        Food food = foods.saveAndFlush(Food.createLocal("두부", null, "가공식품"));
        comparisonItems.saveAndFlush(ComparisonListItem.createLocal(newer, food, (short) 1));

        MockHttpServletRequestBuilder request = get(PATH);
        if (order != null) {
            request.param("order", order);
        }
        int olderIndex = "asc".equals(order) ? 0 : 1;
        int newerIndex = 1 - olderIndex;

        readAsOwner(request)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[%d].listId", olderIndex).value(older.getId()))
                .andExpect(jsonPath("$[%d].foodCount", olderIndex).value(0))
                .andExpect(jsonPath("$[%d].listId", newerIndex).value(newer.getId()))
                .andExpect(jsonPath("$[%d].listName", newerIndex).value("저녁 비교"))
                .andExpect(jsonPath("$[%d].foodCount", newerIndex).value(1))
                .andExpect(jsonPath("$[%d].updatedAt", newerIndex).isString());
    }

    @Test
    void readsTenListsWithTwoSqlStatementsAndAnEmptyCollectionWithOne() {
        List<ComparisonList> lists = IntStream.rangeClosed(1, 10)
                .mapToObj(index -> saveOwnerList("식품 수 집계 목록 " + index))
                .toList();
        Food tofu = saveFood("두부");
        Food milk = saveFood("우유");
        comparisonItems.saveAndFlush(ComparisonListItem.createLocal(lists.get(0), tofu, (short) 1));
        comparisonItems.saveAndFlush(ComparisonListItem.createLocal(lists.get(1), tofu, (short) 1));
        comparisonItems.saveAndFlush(ComparisonListItem.createLocal(lists.get(1), milk, (short) 2));
        Long userWithoutListsId = saveOtherUser().getId();

        var statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        boolean wasEnabled = statistics.isStatisticsEnabled();
        statistics.setStatisticsEnabled(true);
        try {
            long beforeListRead = statistics.getPrepareStatementCount();
            var responses = listService.getComparisonLists(owner.getId(), null);
            long listQueries = statistics.getPrepareStatementCount() - beforeListRead;

            long beforeEmptyRead = statistics.getPrepareStatementCount();
            var emptyResponse = listService.getComparisonLists(userWithoutListsId, null);
            long emptyQueries = statistics.getPrepareStatementCount() - beforeEmptyRead;

            assertThat(listQueries).as("비교 목록 10개 조회 SQL 수").isEqualTo(2);
            assertThat(responses).hasSize(10).allSatisfy(response -> {
                long expectedCount = response.listId().equals(lists.get(0).getId()) ? 1
                        : response.listId().equals(lists.get(1).getId()) ? 2 : 0;
                assertThat(response.foodCount()).isEqualTo(expectedCount);
            });
            assertThat(emptyQueries).as("비교 목록이 없을 때 조회 SQL 수").isEqualTo(1);
            assertThat(emptyResponse).isEmpty();
        } finally {
            statistics.setStatisticsEnabled(wasEnabled);
        }
    }

    @Test
    void returnsAnEmptyArrayWhenTheUserHasNoLists() throws Exception {
        readAsOwner(get(PATH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void rejectsAnUnknownListOrder() throws Exception {
        readAsOwner(get(PATH).param("order", "newest"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
                .andExpect(jsonPath("$.details.fieldErrors[0].field").value("order"));
    }

    @Test
    void returnsListDetailsAndKeepsFoodsWithoutNutritionInDisplayOrder() throws Exception {
        ComparisonList list = comparisonLists.saveAndFlush(
                ComparisonList.createLocal(owner, "우유 종류 비교", new BigDecimal("200"), Unit.mL));
        Food first = foods.saveAndFlush(Food.createLocal("저지방 우유", null, "유제품"));
        Food second = foods.saveAndFlush(Food.createLocal("일반 우유", null, "유제품"));
        comparisonItems.saveAllAndFlush(List.of(
                ComparisonListItem.createLocal(list, second, (short) 2),
                ComparisonListItem.createLocal(list, first, (short) 1)
        ));
        comparisonNutrients.saveAllAndFlush(List.of(
                ComparisonListNutrient.createLocal(list, NutrientCode.SODIUM, Priority.NORMAL, Direction.LOWER, (short) 2),
                ComparisonListNutrient.createLocal(list, NutrientCode.CALCIUM, Priority.HIGH, Direction.HIGHER, (short) 1)
        ));

        readAsOwner(get(PATH + "/{listId}", list.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.listId").value(list.getId()))
                .andExpect(jsonPath("$.listName").value("우유 종류 비교"))
                .andExpect(jsonPath("$.foodCount").value(2))
                .andExpect(jsonPath("$.basis.value").value(200.0))
                .andExpect(jsonPath("$.basis.unit").value("mL"))
                .andExpect(jsonPath("$.nutrients.length()").value(2))
                .andExpect(jsonPath("$.nutrients[0].nutrientCode").value("calcium"))
                .andExpect(jsonPath("$.nutrients[0].priority").value("HIGH"))
                .andExpect(jsonPath("$.nutrients[0].direction").value("HIGHER"))
                .andExpect(jsonPath("$.nutrients[1].nutrientCode").value("sodium"))
                .andExpect(jsonPath("$.foods.length()").value(2))
                .andExpect(jsonPath("$.foods[0].foodId").value(first.getId()))
                .andExpect(jsonPath("$.foods[0].foodName").value("저지방 우유"))
                .andExpect(jsonPath("$.foods[0].foodCategory").value("유제품"))
                .andExpect(jsonPath("$.foods[0].displayOrder").value(1))
                .andExpect(jsonPath("$.foods[0].imageUrl").value(nullValue()))
                .andExpect(jsonPath("$.foods[0].capacity").value(nullValue()))
                .andExpect(jsonPath("$.foods[1].foodId").value(second.getId()))
                .andExpect(jsonPath("$.foods[1].displayOrder").value(2));
    }

    @Test
    void returnsAnEmptyFoodArrayForAnEmptyList() throws Exception {
        ComparisonList list = comparisonLists.saveAndFlush(ComparisonList.createLocal(owner, "빈 목록", null, Unit.g));

        readAsOwner(get(PATH + "/{listId}", list.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.foodCount").value(0))
                .andExpect(jsonPath("$.foods.length()").value(0));
    }

    @Test
    void requiresAuthenticationForBothReadEndpoints() throws Exception {
        ComparisonList list = comparisonLists.saveAndFlush(ComparisonList.createLocal(owner, "내 목록", null, Unit.g));

        mvc.perform(get(PATH))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        mvc.perform(get(PATH + "/{listId}", list.getId()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void forbidsReadingAnotherUsersList() throws Exception {
        ComparisonList list = comparisonLists.saveAndFlush(
                ComparisonList.createLocal(saveOtherUser(), "다른 사용자의 목록", null, Unit.g));

        readAsOwner(get(PATH + "/{listId}", list.getId()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void returnsNotFoundForAnUnknownList() throws Exception {
        readAsOwner(get(PATH + "/{listId}", Long.MAX_VALUE))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void addsTheFirstFoodAndAllowsItInAnotherList() throws Exception {
        ComparisonList first = saveOwnerList("첫 목록");
        ComparisonList second = saveOwnerList("둘째 목록");
        Food food = saveFood("두부");

        addFood(first.getId(), food.getId())
                .andExpect(status().isCreated())
                .andExpect(content().string(""));
        addFood(second.getId(), food.getId()).andExpect(status().isCreated());
        addFood(first.getId(), food.getId())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_COMPARISON_FOOD"));

        readAsOwner(get(PATH + "/{listId}", first.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.foodCount").value(1))
                .andExpect(jsonPath("$.foods[0].foodId").value(food.getId()))
                .andExpect(jsonPath("$.foods[0].displayOrder").value(1));
        assertEquals(1, comparisonItems.countByComparisonList_Id(second.getId()));
    }

    @Test
    void addingFoodUpdatesTheListTimestampAndRecentOrder() throws Exception {
        ComparisonList modified = saveOwnerList("수정할 목록");
        ComparisonList other = saveOwnerList("다른 목록");
        OffsetDateTime oldTime = OffsetDateTime.parse("2020-01-01T00:00:00Z");
        jdbcTemplate.update("UPDATE comparison_lists SET updated_at = ? WHERE id = ?", oldTime, modified.getId());
        jdbcTemplate.update("UPDATE comparison_lists SET updated_at = ? WHERE id = ?",
                OffsetDateTime.parse("2020-01-02T00:00:00Z"), other.getId());
        Food food = saveFood("두부");

        addFood(modified.getId(), food.getId()).andExpect(status().isCreated());

        OffsetDateTime savedTime = jdbcTemplate.queryForObject(
                "SELECT updated_at FROM comparison_lists WHERE id = ?",
                (resultSet, rowNum) -> resultSet.getObject(1, OffsetDateTime.class),
                modified.getId());
        assertThat(savedTime).isAfter(oldTime);
        readAsOwner(get(PATH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].listId").value(modified.getId()))
                .andExpect(jsonPath("$[0].foodCount").value(1));

        addFood(modified.getId(), food.getId())
                .andExpect(status().isConflict());
        OffsetDateTime timeAfterRejectedAddition = jdbcTemplate.queryForObject(
                "SELECT updated_at FROM comparison_lists WHERE id = ?",
                (resultSet, rowNum) -> resultSet.getObject(1, OffsetDateTime.class),
                modified.getId());
        assertThat(timeAfterRejectedAddition).isEqualTo(savedTime);
    }

    @Test
    void appendsAfterTheHighestDisplayOrderWhenAnOrderIsMissing() throws Exception {
        ComparisonList list = saveOwnerList("빈 순서가 있는 목록");
        Food first = saveFood("두부");
        Food third = saveFood("우유");
        Food added = saveFood("사과");
        comparisonItems.saveAllAndFlush(List.of(
                ComparisonListItem.createLocal(list, first, (short) 1),
                ComparisonListItem.createLocal(list, third, (short) 3)
        ));

        addFood(list.getId(), added.getId()).andExpect(status().isCreated());

        readAsOwner(get(PATH + "/{listId}", list.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.foods[2].foodId").value(added.getId()))
                .andExpect(jsonPath("$.foods[2].displayOrder").value(4));
    }

    @Test
    void rejectsFoodAdditionWithoutAuthentication() throws Exception {
        ComparisonList list = saveOwnerList("내 목록");
        mvc.perform(addFoodRequest(list.getId(), saveFood("두부").getId()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void rejectsFoodAdditionWithoutAFoodId() throws Exception {
        ComparisonList list = saveOwnerList("내 목록");
        mvc.perform(post(PATH + "/{listId}/foods", list.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.issue(owner.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details.fieldErrors[0].field").value("foodId"));
    }

    @Test
    void forbidsAddingFoodToAnotherUsersList() throws Exception {
        ComparisonList list = comparisonLists.saveAndFlush(
                ComparisonList.createLocal(saveOtherUser(), "다른 사용자의 목록", null, Unit.g));
        addFood(list.getId(), saveFood("두부").getId())
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        assertEquals(0, comparisonItems.countByComparisonList_Id(list.getId()));
    }

    @Test
    void rejectsFoodAdditionToAnUnknownList() throws Exception {
        addFood(Long.MAX_VALUE, saveFood("두부").getId())
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.details.fieldErrors[0].field").value("listId"));
    }

    @Test
    void rejectsAddingAnUnknownFood() throws Exception {
        ComparisonList list = saveOwnerList("내 목록");
        addFood(list.getId(), Long.MAX_VALUE)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.details.fieldErrors[0].field").value("foodId"));
    }

    @Test
    void acceptsTheTenthFoodAndRejectsTheEleventh() throws Exception {
        ComparisonList list = saveOwnerList("한도 확인 목록");
        saveNineFoods(list);

        addFood(list.getId(), saveFood("열 번째 식품").getId()).andExpect(status().isCreated());
        addFood(list.getId(), saveFood("열한 번째 식품").getId())
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.code").value("FOOD_LIMIT_EXCEEDED"));

        assertEquals(10, comparisonItems.countByComparisonList_Id(list.getId()));
    }

    @Test
    void concurrentFoodAdditionsCanFillOnlyOneRemainingSlot() throws Exception {
        ComparisonList list = saveOwnerList("동시 요청 확인 목록");
        saveNineFoods(list);
        Food first = saveFood("동시 추가 1");
        Food second = saveFood("동시 추가 2");
        CyclicBarrier start = new CyclicBarrier(2);

        try (var executor = Executors.newFixedThreadPool(2)) {
            var firstResult = executor.submit(() -> addFoodConcurrently(start, list.getId(), first.getId()));
            var secondResult = executor.submit(() -> addFoodConcurrently(start, list.getId(), second.getId()));
            assertThat(List.of(firstResult.get(20, TimeUnit.SECONDS), secondResult.get(20, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(201, 422);
        }

        assertEquals(10, comparisonItems.countByComparisonList_Id(list.getId()));
    }

    @Test
    void removesOnlyTheSelectedFoodAndUpdatesTheListTimestamp() throws Exception {
        ComparisonList target = saveOwnerList("식품을 삭제할 목록");
        ComparisonList other = saveOwnerList("다른 목록");
        Food first = saveFood("두부");
        Food removed = saveFood("우유");
        Food last = saveFood("사과");
        comparisonItems.saveAllAndFlush(List.of(
                ComparisonListItem.createLocal(target, first, (short) 1),
                ComparisonListItem.createLocal(target, removed, (short) 2),
                ComparisonListItem.createLocal(target, last, (short) 3),
                ComparisonListItem.createLocal(other, removed, (short) 1)
        ));
        OffsetDateTime oldTime = OffsetDateTime.parse("2020-01-01T00:00:00Z");
        jdbcTemplate.update("UPDATE comparison_lists SET updated_at = ? WHERE id = ?", oldTime, target.getId());

        removeFoodAsOwner(target.getId(), removed.getId())
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        readAsOwner(get(PATH + "/{listId}", target.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.foodCount").value(2))
                .andExpect(jsonPath("$.foods.length()").value(2))
                .andExpect(jsonPath("$.foods[0].foodId").value(first.getId()))
                .andExpect(jsonPath("$.foods[0].displayOrder").value(1))
                .andExpect(jsonPath("$.foods[1].foodId").value(last.getId()))
                .andExpect(jsonPath("$.foods[1].displayOrder").value(2));
        readAsOwner(get(PATH + "/{listId}", other.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.foods[0].foodId").value(removed.getId()));
        assertTrue(foods.existsById(removed.getId()));
        assertThat(comparisonLists.findById(target.getId()).orElseThrow().getUpdatedAt()).isAfter(oldTime);
    }

    @Test
    void requiresAuthenticationToRemoveFood() throws Exception {
        ComparisonList list = saveOwnerList("내 목록");
        Food food = saveFood("두부");
        comparisonItems.saveAndFlush(ComparisonListItem.createLocal(list, food, (short) 1));

        mvc.perform(delete(PATH + "/{listId}/foods/{foodId}", list.getId(), food.getId()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        assertEquals(1, comparisonItems.countByComparisonList_Id(list.getId()));
    }

    @Test
    void forbidsRemovingFoodFromAnotherUsersList() throws Exception {
        ComparisonList list = comparisonLists.saveAndFlush(
                ComparisonList.createLocal(saveOtherUser(), "다른 사용자의 목록", null, Unit.g));
        Food food = saveFood("두부");
        comparisonItems.saveAndFlush(ComparisonListItem.createLocal(list, food, (short) 1));

        removeFoodAsOwner(list.getId(), food.getId())
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        assertEquals(1, comparisonItems.countByComparisonList_Id(list.getId()));
    }

    @Test
    void returnsNotFoundWhenRemovingFoodFromAnUnknownList() throws Exception {
        removeFoodAsOwner(Long.MAX_VALUE, saveFood("두부").getId())
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.details.fieldErrors[0].field").value("listId"));
    }

    @Test
    void deletesOwnedListAndItsSettingsWhilePreservingSharedFood() throws Exception {
        ComparisonList target = saveOwnerList("삭제할 목록");
        ComparisonList remaining = saveOwnerList("남길 목록");
        Food sharedFood = saveFood("두부");
        comparisonItems.saveAllAndFlush(List.of(
                ComparisonListItem.createLocal(target, sharedFood, (short) 1),
                ComparisonListItem.createLocal(remaining, sharedFood, (short) 1)
        ));
        comparisonNutrients.saveAndFlush(ComparisonListNutrient.createLocal(
                target, NutrientCode.PROTEIN, Priority.HIGH, Direction.HIGHER, (short) 1));

        deleteAsOwner(target.getId())
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        assertThat(comparisonLists.findById(target.getId())).isEmpty();
        assertEquals(0, comparisonItems.countByComparisonList_Id(target.getId()));
        assertThat(comparisonNutrients.findByComparisonList_IdOrderByDisplayOrder(target.getId())).isEmpty();
        assertTrue(foods.existsById(sharedFood.getId()));
        assertEquals(1, comparisonItems.countByComparisonList_Id(remaining.getId()));
        readAsOwner(get(PATH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].listId").value(remaining.getId()));
        readAsOwner(get(PATH + "/{listId}", target.getId()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void requiresAuthenticationToDeleteAList() throws Exception {
        ComparisonList list = saveOwnerList("내 목록");

        mvc.perform(delete(PATH + "/{listId}", list.getId()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        assertTrue(comparisonLists.existsById(list.getId()));
    }

    @Test
    void forbidsDeletingAnotherUsersList() throws Exception {
        ComparisonList list = comparisonLists.saveAndFlush(
                ComparisonList.createLocal(saveOtherUser(), "다른 사용자의 목록", null, Unit.g));

        deleteAsOwner(list.getId())
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        assertTrue(comparisonLists.existsById(list.getId()));
    }

    @Test
    void returnsNotFoundWhenDeletingAnUnknownList() throws Exception {
        deleteAsOwner(Long.MAX_VALUE)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.details.fieldErrors[0].field").value("listId"));
    }

    @Test
    void returnsNotFoundWhenFoodIsRegisteredOnlyInAnotherList() throws Exception {
        ComparisonList target = saveOwnerList("내 목록");
        ComparisonList other = saveOwnerList("다른 목록");
        Food food = saveFood("두부");
        comparisonItems.saveAndFlush(ComparisonListItem.createLocal(other, food, (short) 1));

        removeFoodAsOwner(target.getId(), food.getId())
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.details.fieldErrors[0].field").value("foodId"));
        assertEquals(1, comparisonItems.countByComparisonList_Id(other.getId()));
    }

    private ResultActions removeFoodAsOwner(long listId, long foodId) throws Exception {
        return mvc.perform(delete(PATH + "/{listId}/foods/{foodId}", listId, foodId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.issue(owner.getId())));
    }

    private ResultActions deleteAsOwner(long listId) throws Exception {
        return mvc.perform(delete(PATH + "/{listId}", listId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.issue(owner.getId())));
    }

    @Test
    void renamingAListKeepsItsBasisAndNutrients() throws Exception {
        ComparisonList list = comparisonLists.saveAndFlush(
                ComparisonList.createLocal(owner, "기존 이름", new BigDecimal("200"), Unit.g));
        comparisonNutrients.saveAndFlush(ComparisonListNutrient.createLocal(
                list, NutrientCode.PROTEIN, Priority.HIGH, Direction.HIGHER, (short) 1));

        patchListAsOwner(list.getId(), """
                {"listName":"새 이름"}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.listName").value("새 이름"))
                .andExpect(jsonPath("$.basis.value").value(200.0))
                .andExpect(jsonPath("$.basis.unit").value("g"))
                .andExpect(jsonPath("$.nutrients[0].nutrientCode").value("protein"));
        assertEquals("새 이름", comparisonLists.findById(list.getId()).orElseThrow().getListName());
    }

    @Test
    void updatesBasisValueAndUnitIndependently() throws Exception {
        ComparisonList list = saveOwnerList("기준량 변경 목록");

        patchListAsOwner(list.getId(), """
                {"basis":{"value":200,"unit":null}}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.basis.value").value(200.0))
                .andExpect(jsonPath("$.basis.unit").value("g"));
        patchListAsOwner(list.getId(), """
                {"basis":{"unit":"mL"}}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.basis.value").value(200.0))
                .andExpect(jsonPath("$.basis.unit").value("mL"));
        readAsOwner(get(PATH + "/{listId}", list.getId()))
                .andExpect(jsonPath("$.basis.value").value(200.0))
                .andExpect(jsonPath("$.basis.unit").value("mL"));
    }

    @Test
    void replacesNutrientsInRequestOrderAndKeepsOtherListsIntact() throws Exception {
        ComparisonList target = saveOwnerList("수정할 목록");
        ComparisonList other = comparisonLists.saveAndFlush(
                ComparisonList.createLocal(saveOtherUser(), "다른 사용자 목록", null, Unit.g));
        comparisonNutrients.saveAllAndFlush(List.of(
                ComparisonListNutrient.createLocal(target, NutrientCode.PROTEIN, Priority.LOW, Direction.HIGHER, (short) 1),
                ComparisonListNutrient.createLocal(target, NutrientCode.SUGAR, Priority.NORMAL, Direction.HIGHER, (short) 2),
                ComparisonListNutrient.createLocal(other, NutrientCode.CALCIUM, Priority.HIGH, Direction.HIGHER, (short) 1)
        ));

        patchListAsOwner(target.getId(), """
                {"nutrients":[
                    {"nutrientCode":"sugar","priority":"HIGH","direction":"LOWER"},
                    {"nutrientCode":"sodium","priority":"LOW","direction":"LOWER"}
                ]}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nutrients[0].nutrientCode").value("sugar"))
                .andExpect(jsonPath("$.nutrients[1].nutrientCode").value("sodium"));

        readAsOwner(get(PATH + "/{listId}", target.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nutrients.length()").value(2))
                .andExpect(jsonPath("$.nutrients[0].nutrientCode").value("sugar"))
                .andExpect(jsonPath("$.nutrients[0].priority").value("HIGH"))
                .andExpect(jsonPath("$.nutrients[0].direction").value("LOWER"))
                .andExpect(jsonPath("$.nutrients[1].nutrientCode").value("sodium"));
        assertThat(comparisonNutrients.findByComparisonList_IdOrderByDisplayOrder(other.getId()))
                .extracting(ComparisonListNutrient::getId)
                .containsExactly(new ComparisonListNutrientId(other.getId(), NutrientCode.CALCIUM));
    }

    @Test
    void anEmptyNutrientArrayReappliesOnboardingInSelectionOrder() throws Exception {
        owner.updateOnboarding(owner.getName(), true, List.of(
                new NutrientSelection(NutrientCode.SUGAR, Priority.HIGH, Direction.LOWER, 2),
                new NutrientSelection(NutrientCode.PROTEIN, Priority.LOW, Direction.HIGHER, 1)
        ));
        owner = users.saveAndFlush(owner);
        ComparisonList list = saveOwnerList("온보딩을 다시 적용할 목록");

        patchListAsOwner(list.getId(), """
                {"nutrients":[]}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nutrients.length()").value(2))
                .andExpect(jsonPath("$.nutrients[0].nutrientCode").value("protein"))
                .andExpect(jsonPath("$.nutrients[1].nutrientCode").value("sugar"));
        assertThat(comparisonNutrients.findByComparisonList_IdOrderByDisplayOrder(list.getId()))
                .extracting(ComparisonListNutrient::getId)
                .containsExactly(new ComparisonListNutrientId(list.getId(), NutrientCode.PROTEIN),
                        new ComparisonListNutrientId(list.getId(), NutrientCode.SUGAR));
    }

    @Test
    void rollsBackTheListRenameWhenOnboardingSettingsAreMissing() throws Exception {
        ComparisonList list = saveOwnerList("기존 이름");

        patchListAsOwner(list.getId(), """
                {"listName":"저장되면 안 되는 이름","nutrients":[]}
                """)
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.code").value("UNPROCESSABLE_ENTITY"))
                .andExpect(jsonPath("$.details.reason").value("ONBOARDING_NUTRIENTS_REQUIRED"));
        assertEquals("기존 이름", comparisonLists.findById(list.getId()).orElseThrow().getListName());
    }

    @Test
    void permitsAChangeToItsOwnNormalizedNameAndRejectsAnotherListsName() throws Exception {
        ComparisonList target = saveOwnerList("아침 Protein");
        saveOwnerList("저녁 비교");

        patchListAsOwner(target.getId(), """
                {"listName":"아침protein"}
                """).andExpect(status().isOk());
        patchListAsOwner(target.getId(), """
                {"listName":"저녁비교"}
                """)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_RESOURCE"))
                .andExpect(jsonPath("$.details.fieldErrors[0].field").value("listName"));
        assertEquals("아침protein", comparisonLists.findById(target.getId()).orElseThrow().getListName());
    }

    @Test
    void allowsOnlyOneConcurrentCreateOrRenameWithTheSameNormalizedName() throws Exception {
        ComparisonList existing = saveOwnerList("기존 목록");
        String createBody = NAMED_REQUEST.replace("아침 비교", "아침 Protein");
        String renameBody = """
                {"listName":"아침protein"}
                """;
        CyclicBarrier start = new CyclicBarrier(2);

        try (var executor = Executors.newFixedThreadPool(2)) {
            var createResult = executor.submit(() ->
                    runConcurrentNameRequest(start, () -> create(createBody), 201));
            var renameResult = executor.submit(() ->
                    runConcurrentNameRequest(start, () -> patchListAsOwner(existing.getId(), renameBody), 200));

            int createStatus = createResult.get(20, TimeUnit.SECONDS);
            int renameStatus = renameResult.get(20, TimeUnit.SECONDS);
            assertThat(List.of(createStatus, renameStatus)).containsOnlyOnce(409);
            assertThat(comparisonLists.findAllByUser_IdOrderByUpdatedAtDesc(owner.getId()))
                    .extracting(ComparisonList::getListName)
                    .containsExactlyInAnyOrderElementsOf(createStatus == 201
                            ? List.of("아침 Protein", "기존 목록")
                            : List.of("아침protein"));
        }
    }

    @Test
    void allowsOnlyOneConcurrentRenameWithTheSameNormalizedName() throws Exception {
        ComparisonList first = saveOwnerList("첫 번째 목록");
        ComparisonList second = saveOwnerList("두 번째 목록");
        CyclicBarrier start = new CyclicBarrier(2);

        try (var executor = Executors.newFixedThreadPool(2)) {
            var firstResult = executor.submit(() -> runConcurrentNameRequest(start,
                    () -> patchListAsOwner(first.getId(), """
                            {"listName":"아침 Protein"}
                            """), 200));
            var secondResult = executor.submit(() -> runConcurrentNameRequest(start,
                    () -> patchListAsOwner(second.getId(), """
                            {"listName":"아침protein"}
                            """), 200));

            int firstStatus = firstResult.get(20, TimeUnit.SECONDS);
            int secondStatus = secondResult.get(20, TimeUnit.SECONDS);
            assertThat(List.of(firstStatus, secondStatus)).containsExactlyInAnyOrder(200, 409);
            assertThat(comparisonLists.findAllByUser_IdOrderByUpdatedAtDesc(owner.getId()))
                    .extracting(ComparisonList::getListName)
                    .containsExactlyInAnyOrderElementsOf(firstStatus == 200
                            ? List.of("아침 Protein", "두 번째 목록")
                            : List.of("첫 번째 목록", "아침protein"));
        }
    }

    @ParameterizedTest
    @MethodSource("invalidPatchRequests")
    void rejectsInvalidPatchRequestsWithoutSavingTheNewName(String changes, String field) throws Exception {
        ComparisonList list = saveOwnerList("기존 이름");

        patchListAsOwner(list.getId(), """
                {"listName":"저장되면 안 되는 이름",%s}
                """.formatted(changes))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
                .andExpect(jsonPath("$.details.fieldErrors[0].field").value(field));
        assertEquals("기존 이름", comparisonLists.findById(list.getId()).orElseThrow().getListName());
    }

    static Stream<Arguments> invalidPatchRequests() {
        return Stream.of(
                Arguments.of("\"basis\":{\"value\":0.0004}", "basis.value"),
                Arguments.of("\"basis\":{\"value\":-1}", "basis.value"),
                Arguments.of("\"basis\":{\"value\":10000000}", "basis.value"),
                Arguments.of("\"nutrients\":[null]", "nutrients[0]"),
                Arguments.of("\"nutrients\":[{\"priority\":\"LOW\",\"direction\":\"HIGHER\"}]",
                        "nutrients[0].nutrientCode"),
                Arguments.of("\"nutrients\":[{\"nutrientCode\":\"protein\",\"direction\":\"HIGHER\"}]",
                        "nutrients[0].priority"),
                Arguments.of("\"nutrients\":[{\"nutrientCode\":\"protein\",\"priority\":\"LOW\"}]",
                        "nutrients[0].direction"),
                Arguments.of("\"nutrients\":[%s,%s]".formatted(PROTEIN, PROTEIN), "nutrients"),
                Arguments.of("\"nutrients\":[%s]".formatted(String.join(",", java.util.Collections.nCopies(11, PROTEIN))),
                        "nutrients")
        );
    }

    @Test
    void requiresAuthenticationAndOwnershipAndReturnsNotFoundForAMissingList() throws Exception {
        ComparisonList otherList = comparisonLists.saveAndFlush(
                ComparisonList.createLocal(saveOtherUser(), "다른 사용자 목록", null, Unit.g));

        mvc.perform(patch(PATH + "/{listId}", otherList.getId())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        patchListAsOwner(otherList.getId(), "{}")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        patchListAsOwner(Long.MAX_VALUE, "{}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void comparesOneFoodUsingTheRequestedBasis() throws Exception {
        ComparisonList list = saveOwnerList("우유 비교");
        Food milk = saveFood("우유");
        comparisonItems.saveAndFlush(ComparisonListItem.createLocal(list, milk, (short) 1));
        saveNutrition(milk, new BigDecimal("200"), " ML ", BigDecimal.TEN);

        readAsOwner(compareRequest(list.getId(), """
                {"basis":{"value":100,"unit":"mL"}}
                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.listId").value(list.getId()))
                .andExpect(jsonPath("$.basis.value").value(100))
                .andExpect(jsonPath("$.basis.unit").value("mL"))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].foodId").value(milk.getId()))
                .andExpect(jsonPath("$.items[0].foodName").value("우유"))
                .andExpect(jsonPath("$.items[0].missingStatus").value("NONE"))
                .andExpect(jsonPath("$.items[0].normalizationStatus").value("AVAILABLE"))
                .andExpect(jsonPath("$.items[0].nutrients.protein").value(4))
                .andExpect(jsonPath("$.items[0].nutrients.transFat").value(0));
    }

    @Test
    void usesTheTruncatedBasisForBothTheResponseAndTheCalculation() throws Exception {
        ComparisonList list = saveOwnerList("비교 기준량 버림 검증");
        Food food = saveFood("기준량 버림 대상 식품");
        comparisonItems.saveAndFlush(ComparisonListItem.createLocal(list, food, (short) 1));
        saveNutrition(food, new BigDecimal("8"), "g", BigDecimal.TEN);

        readAsOwner(compareRequest(list.getId(), """
                {"basis":{"value":1.2349,"unit":"g"}}
                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.basis.value").value(1.234))
                .andExpect(jsonPath("$.items[0].nutrients.protein").value(1.234));
    }

    @ParameterizedTest
    @MethodSource("comparisonRoundingBoundaries")
    void roundsNormalizedNutrientsAtTheFourthDecimal(String requestedValue, double expectedProtein) throws Exception {
        ComparisonList list = saveOwnerList("환산 반올림 검증");
        Food food = saveFood("반올림 대상 식품");
        comparisonItems.saveAndFlush(ComparisonListItem.createLocal(list, food, (short) 1));
        saveNutrition(food, new BigDecimal("64"), "g", BigDecimal.TEN);

        readAsOwner(compareRequest(list.getId(), """
                {"basis":{"value":%s,"unit":"g"}}
                """.formatted(requestedValue)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].normalizationStatus").value("AVAILABLE"))
                .andExpect(jsonPath("$.items[0].nutrients.protein").value(expectedProtein));
    }

    static Stream<Arguments> comparisonRoundingBoundaries() {
        return Stream.of(
                Arguments.of("1.003", 0.125),
                Arguments.of("1.004", 0.126),
                Arguments.of("1.005", 0.126)
        );
    }

    @Test
    void marksFoodAsUnavailableWhenAllStoredNutrientsAreNull() throws Exception {
        ComparisonList list = saveOwnerList("모든 영양성분이 누락된 목록");
        Food food = saveFood("성분값이 모두 누락된 식품");
        comparisonItems.saveAndFlush(ComparisonListItem.createLocal(list, food, (short) 1));
        foodNutrition.saveAndFlush(FoodNutrition.createLocal(
                food, BigDecimal.TEN, "g", null,
                null, null, null, null, null, null, null, null, null, null, null
        ));

        ResultActions response = readAsOwner(compareRequest(list.getId(), """
                {"basis":{"value":100,"unit":"g"}}
                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].foodId").value(food.getId()))
                .andExpect(jsonPath("$.items[0].missingStatus").value("ALL"))
                .andExpect(jsonPath("$.items[0].normalizationStatus").value("UNAVAILABLE"));
        for (String nutrient : List.of("energy", "carbohydrate", "protein", "fat", "sugar", "sodium",
                "saturatedFat", "transFat", "cholesterol", "calcium", "dietaryFiber")) {
            response.andExpect(jsonPath("$.items[0].nutrients.%s", nutrient).value(nullValue()));
        }
    }

    @Test
    void readsTenFoodsWithThreeSqlStatementsPerComparisonService() {
        ComparisonList list = saveOwnerList("조회 쿼리 수 검증 목록");
        comparisonNutrients.saveAndFlush(ComparisonListNutrient.createLocal(
                list, NutrientCode.PROTEIN, Priority.HIGH, Direction.HIGHER, (short) 1));
        List<Food> orderedFoods = IntStream.rangeClosed(1, 10)
                .mapToObj(order -> saveFood("비교 식품 " + order))
                .toList();
        for (int index = orderedFoods.size() - 1; index >= 0; index--) {
            Food food = orderedFoods.get(index);
            comparisonItems.saveAndFlush(ComparisonListItem.createLocal(list, food, (short) (index + 1)));
            if (index != 4) {
                saveNutrition(food, BigDecimal.valueOf(200), "g", BigDecimal.TEN);
            }
        }

        var statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        boolean wasEnabled = statistics.isStatisticsEnabled();
        statistics.setStatisticsEnabled(true);
        try {
            long beforeDetail = statistics.getPrepareStatementCount();
            var detail = detailService.getComparisonDetail(owner.getId(), list.getId());
            long detailQueries = statistics.getPrepareStatementCount() - beforeDetail;

            long beforeCompare = statistics.getPrepareStatementCount();
            var comparison = compareService.compareComparisonList(owner.getId(), list.getId(),
                    new CompareComparisonListRequest(new BasisRequest(BigDecimal.valueOf(100), Unit.g)));
            long compareQueries = statistics.getPrepareStatementCount() - beforeCompare;

            assertThat(detailQueries).as("상세 조회 SQL 수").isEqualTo(3);
            assertThat(compareQueries).as("영양성분 비교 SQL 수").isEqualTo(3);
            List<Long> expectedFoodIds = orderedFoods.stream().map(Food::getId).toList();
            assertThat(detail.foods()).extracting(food -> food.foodId()).containsExactlyElementsOf(expectedFoodIds);
            assertThat(comparison.items()).extracting(item -> item.foodId()).containsExactlyElementsOf(expectedFoodIds);
            var missingItem = comparison.items().get(4);
            assertThat(missingItem.foodName()).isEqualTo(orderedFoods.get(4).getFoodName());
            assertThat(missingItem.missingStatus()).isEqualTo(MissingStatus.ALL);
            assertThat(missingItem.normalizationStatus()).isEqualTo(NormalizationStatus.UNAVAILABLE);
        } finally {
            statistics.setStatisticsEnabled(wasEnabled);
        }
    }

    @Test
    void keepsFoodOrderAndDistinguishesMissingNutrientsFromMissingNutrition() throws Exception {
        ComparisonList list = saveOwnerList("일부 영양정보가 없는 목록");
        Food missing = saveFood("영양정보 없음");
        Food partial = saveFood("칼슘 값 없음");
        comparisonItems.saveAllAndFlush(List.of(
                ComparisonListItem.createLocal(list, missing, (short) 2),
                ComparisonListItem.createLocal(list, partial, (short) 1)
        ));
        saveNutrition(partial, new BigDecimal("200"), "g", null);

        readAsOwner(compareRequest(list.getId(), """
                {"basis":{"value":100,"unit":"g"}}
                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].foodId").value(partial.getId()))
                .andExpect(jsonPath("$.items[0].missingStatus").value("PARTIAL"))
                .andExpect(jsonPath("$.items[0].normalizationStatus").value("PARTIAL"))
                .andExpect(jsonPath("$.items[0].nutrients.calcium").value(nullValue()))
                .andExpect(jsonPath("$.items[0].nutrients.protein").value(4))
                .andExpect(jsonPath("$.items[1].foodId").value(missing.getId()))
                .andExpect(jsonPath("$.items[1].missingStatus").value("ALL"))
                .andExpect(jsonPath("$.items[1].normalizationStatus").value("UNAVAILABLE"))
                .andExpect(jsonPath("$.items[1].nutrients.protein").value(nullValue()));
    }

    @ParameterizedTest
    @MethodSource("unusableOriginalComparisonBases")
    void marksFoodAsUnavailableWhenItsOriginalBasisCannotBeUsed(BigDecimal originalValue, String originalUnit)
            throws Exception {
        ComparisonList list = saveOwnerList("환산할 수 없는 목록");
        Food food = saveFood("원본 기준량을 사용할 수 없는 식품");
        comparisonItems.saveAndFlush(ComparisonListItem.createLocal(list, food, (short) 1));
        saveNutrition(food, originalValue, originalUnit, BigDecimal.TEN);

        readAsOwner(compareRequest(list.getId(), """
                {"basis":{"value":100,"unit":"g"}}
                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].missingStatus").value("NONE"))
                .andExpect(jsonPath("$.items[0].normalizationStatus").value("UNAVAILABLE"))
                .andExpect(jsonPath("$.items[0].nutrients.protein").value(nullValue()))
                .andExpect(jsonPath("$.items[0].nutrients.transFat").value(nullValue()));
    }

    static Stream<Arguments> unusableOriginalComparisonBases() {
        return Stream.of(
                Arguments.of(null, "g"),
                Arguments.of(BigDecimal.ZERO, "g"),
                Arguments.of(new BigDecimal("0.0004"), "g"),
                Arguments.of(BigDecimal.TEN, "mL"),
                Arguments.of(BigDecimal.TEN, "개")
        );
    }

    @ParameterizedTest
    @MethodSource("invalidComparisonRequests")
    void rejectsAnInvalidRequestedComparisonBasis(String body, String field) throws Exception {
        ComparisonList list = saveOwnerList("잘못된 기준량 검증");

        readAsOwner(compareRequest(list.getId(), body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
                .andExpect(jsonPath("$.details.fieldErrors[0].field").value(field));
    }

    static Stream<Arguments> invalidComparisonRequests() {
        return Stream.of(
                Arguments.of("{}", "basis"),
                Arguments.of("{\"basis\":{\"unit\":\"g\"}}", "basis.value"),
                Arguments.of("{\"basis\":{\"value\":0,\"unit\":\"g\"}}", "basis.value"),
                Arguments.of("{\"basis\":{\"value\":0.0004,\"unit\":\"g\"}}", "basis.value"),
                Arguments.of("{\"basis\":{\"value\":10000000,\"unit\":\"g\"}}", "basis.value"),
                Arguments.of("{\"basis\":{\"value\":100}}", "basis.unit"),
                Arguments.of("{\"basis\":{\"value\":100,\"unit\":\"kg\"}}", "basis.unit")
        );
    }

    @Test
    void enforcesAuthenticationOwnershipAndAtLeastOneFoodBeforeComparing() throws Exception {
        ComparisonList empty = saveOwnerList("빈 비교 목록");
        ComparisonList other = comparisonLists.saveAndFlush(
                ComparisonList.createLocal(saveOtherUser(), "다른 사용자 목록", null, Unit.g));
        String body = """
                {"basis":{"value":100,"unit":"g"}}
                """;

        mvc.perform(compareRequest(empty.getId(), body)).andExpect(status().isUnauthorized());
        readAsOwner(compareRequest(other.getId(), body)).andExpect(status().isForbidden());
        readAsOwner(compareRequest(Long.MAX_VALUE, body)).andExpect(status().isNotFound());
        readAsOwner(compareRequest(empty.getId(), body))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.code").value("UNPROCESSABLE_ENTITY"));
    }

    private static MockHttpServletRequestBuilder compareRequest(long listId, String body) {
        return post(PATH + "/{listId}/compare", listId).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private void saveNutrition(Food food, BigDecimal value, String unit, BigDecimal calcium) {
        foodNutrition.saveAndFlush(FoodNutrition.createLocal(
                food, value, unit, null,
                BigDecimal.TEN, BigDecimal.ONE, new BigDecimal("8"), BigDecimal.ONE,
                BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ZERO,
                BigDecimal.ONE, calcium, BigDecimal.ONE
        ));
    }

    private ResultActions patchListAsOwner(long listId, String body) throws Exception {
        return readAsOwner(patch(PATH + "/{listId}", listId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private ComparisonList saveOwnerList(String name) {
        return comparisonLists.saveAndFlush(ComparisonList.createLocal(owner, name, null, Unit.g));
    }

    private Food saveFood(String name) {
        return foods.saveAndFlush(Food.createLocal(name, null, null));
    }

    private void saveNineFoods(ComparisonList list) {
        comparisonItems.saveAllAndFlush(IntStream.rangeClosed(1, 9)
                .mapToObj(order -> ComparisonListItem.createLocal(list, saveFood("기존 식품 " + order), (short) order))
                .toList());
    }

    private static MockHttpServletRequestBuilder addFoodRequest(long listId, long foodId) {
        return post(PATH + "/{listId}/foods", listId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"foodId\": %d}".formatted(foodId));
    }

    private ResultActions addFood(long listId, long foodId) throws Exception {
        return mvc.perform(addFoodRequest(listId, foodId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.issue(owner.getId())));
    }

    private int addFoodConcurrently(CyclicBarrier start, long listId, long foodId) throws Exception {
        start.await(10, TimeUnit.SECONDS);
        ResultActions result = addFood(listId, foodId);
        int status = result.andReturn().getResponse().getStatus();
        if (status == 422) {
            result.andExpect(jsonPath("$.code").value("FOOD_LIMIT_EXCEEDED"));
        }
        return status;
    }

    private ResultActions readAsOwner(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.issue(owner.getId())));
    }

    private User saveOtherUser() {
        return users.saveAndFlush(User.createLocal(UUID.randomUUID() + "@example.test", "test-hash", "다른 사용자"));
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

    private int runConcurrentNameRequest(
            CyclicBarrier start, Callable<ResultActions> request, int expectedSuccessStatus
    ) throws Exception {
        start.await(10, TimeUnit.SECONDS);
        ResultActions result = request.call();
        int actualStatus = result.andReturn().getResponse().getStatus();
        if (actualStatus == 409) {
            result.andExpect(jsonPath("$.code").value("DUPLICATE_RESOURCE"))
                    .andExpect(jsonPath("$.details.fieldErrors[0].field").value("listName"));
        } else {
            result.andExpect(status().is(expectedSuccessStatus));
        }
        return actualStatus;
    }

    private void expectCreatedList(ResultActions response, String name, BigDecimal basis, Unit unit) throws Exception {
        response.andExpect(status().isCreated());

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
