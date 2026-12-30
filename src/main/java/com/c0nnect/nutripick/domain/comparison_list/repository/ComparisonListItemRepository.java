package com.c0nnect.nutripick.domain.comparison_list.repository;

import com.c0nnect.nutripick.domain.comparison_list.entity.ComparisonListItem;
import com.c0nnect.nutripick.domain.comparison_list.entity.ComparisonListItemId;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ComparisonListItemRepository extends JpaRepository<ComparisonListItem, ComparisonListItemId> {
    @EntityGraph(attributePaths = "food")
    List<ComparisonListItem> findAllWithFoodByComparisonList_IdOrderByDisplayOrderAsc(Long listId);
    List<ComparisonListItem> findAllByComparisonList_IdOrderByDisplayOrderAsc(Long listId);
    long countByComparisonList_Id(Long listId);

    interface ListFoodCount {
        Long getListId();
        Long getFoodCount();
    }

    @Query("""
    SELECT item.comparisonList.id AS listId, COUNT(item) AS foodCount
    FROM ComparisonListItem item
    WHERE item.comparisonList.id IN :listIds
    GROUP BY item.comparisonList.id
    """)
    List<ListFoodCount> countFoodsByListIds(@Param("listIds") List<Long> listIds);
}
