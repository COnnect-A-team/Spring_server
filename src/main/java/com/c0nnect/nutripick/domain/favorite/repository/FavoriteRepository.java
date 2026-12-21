package com.c0nnect.nutripick.domain.favorite.repository;

import com.c0nnect.nutripick.domain.favorite.entity.Favorite;
import com.c0nnect.nutripick.domain.favorite.entity.FavoriteId;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FavoriteRepository extends JpaRepository<Favorite, FavoriteId> {

    @EntityGraph(attributePaths = "food")
    Page<Favorite> findByUser_IdOrderByCreatedAtDescFood_IdDesc(Long userId, Pageable pageable);
}
