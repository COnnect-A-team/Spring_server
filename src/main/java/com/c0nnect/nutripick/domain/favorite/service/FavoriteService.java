package com.c0nnect.nutripick.domain.favorite.service;

import com.c0nnect.nutripick.domain.favorite.dto.response.AddFavoriteResponse;
import com.c0nnect.nutripick.domain.favorite.dto.response.DeleteFavoriteResponse;
import com.c0nnect.nutripick.domain.favorite.dto.response.FavoriteListResponse;
import com.c0nnect.nutripick.domain.favorite.entity.Favorite;
import com.c0nnect.nutripick.domain.favorite.entity.FavoriteId;
import com.c0nnect.nutripick.domain.favorite.repository.FavoriteRepository;
import com.c0nnect.nutripick.domain.food.entity.Food;
import com.c0nnect.nutripick.domain.food.repository.FoodRepository;
import com.c0nnect.nutripick.domain.user.entity.User;
import com.c0nnect.nutripick.domain.user.repository.UserRepository;
import com.c0nnect.nutripick.global.error.CustomException;
import com.c0nnect.nutripick.global.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class FavoriteService {

    private final FavoriteRepository favoriteRepository;
    private final UserRepository userRepository;
    private final FoodRepository foodRepository;

    @Transactional
    public AddFavoriteResponse addFavorite(Long userId, Long foodId) {
        User user = userRepository.findForUpdateById(userId)
                .orElseThrow(() -> new CustomException(ErrorCode.NOT_FOUND));
        Food food = foodRepository.findById(foodId)
                .orElseThrow(() -> CustomException.forField(
                        ErrorCode.NOT_FOUND, "foodId", "해당 식품을 찾을 수 없습니다."
                ));

        if (favoriteRepository.existsById(new FavoriteId(userId, foodId))) {
            throw new CustomException(ErrorCode.DUPLICATE_RESOURCE);
        }

        Favorite favorite = favoriteRepository.saveAndFlush(Favorite.create(user, food));
        return new AddFavoriteResponse(userId, foodId, favorite.getCreatedAt());
    }

    @Transactional(readOnly = true)
    public FavoriteListResponse getFavorites(Long userId, int page, int size) {
        Page<Favorite> favorites = favoriteRepository.findByUser_IdOrderByCreatedAtDescFood_IdDesc(
                userId, PageRequest.of(page, size)
        );

        return new FavoriteListResponse(
                favorites.map(this::toFavoriteItem).getContent(),
                favorites.getNumber(),
                favorites.getSize(),
                favorites.getTotalElements(),
                favorites.getTotalPages()
        );
    }

    @Transactional
    public DeleteFavoriteResponse deleteFavorite(Long userId, Long foodId) {
        userRepository.findForUpdateById(userId)
                .orElseThrow(() -> new CustomException(ErrorCode.NOT_FOUND));

        Favorite favorite = favoriteRepository.findById(new FavoriteId(userId, foodId))
                .orElseThrow(() -> new CustomException(ErrorCode.NOT_FOUND));
        favoriteRepository.delete(favorite);
        return new DeleteFavoriteResponse(true);
    }

    private FavoriteListResponse.FavoriteItem toFavoriteItem(Favorite favorite) {
        Food food = favorite.getFood();
        return new FavoriteListResponse.FavoriteItem(
                food.getId(),
                food.getFoodName(),
                food.getManufacturerName(),
                food.getFoodCategory(),
                null, // 식품 이미지 저장 및 조회 기능 구현 후 연결
                favorite.getCreatedAt()
        );
    }
}
