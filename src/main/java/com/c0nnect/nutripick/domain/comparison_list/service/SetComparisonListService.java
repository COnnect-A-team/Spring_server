package com.c0nnect.nutripick.domain.comparison_list.service;

import com.c0nnect.nutripick.domain.comparison_list.dto.reqeust.SetComparisonListRequest;
import com.c0nnect.nutripick.domain.comparison_list.dto.response.NutrientResponse;
import com.c0nnect.nutripick.domain.comparison_list.dto.response.SetComparisonListResponse;
import com.c0nnect.nutripick.domain.comparison_list.entity.ComparisonList;
import com.c0nnect.nutripick.domain.comparison_list.entity.ListNutrient.ComparisonListNutrient;
import com.c0nnect.nutripick.domain.comparison_list.model.NutrientCode;
import com.c0nnect.nutripick.domain.comparison_list.repository.ComparisonListNutrientRepository;
import com.c0nnect.nutripick.domain.comparison_list.repository.ComparisonListRepository;
import com.c0nnect.nutripick.domain.food.model.BasisResponse;
import com.c0nnect.nutripick.domain.food.model.Unit;
import com.c0nnect.nutripick.global.error.CustomException;
import com.c0nnect.nutripick.global.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class SetComparisonListService {
    private final ComparisonAccessService comparisonAccessService;
    private final ComparisonListRepository comparisonListRepository;
    private final ComparisonListNutrientRepository comparisonListNutrientRepository;

    @Transactional
    public SetComparisonListResponse setComparisonList(Long userId, Long listId, SetComparisonListRequest request){
        ComparisonList list = comparisonAccessService.getOwnedComparisonList(userId, listId);

        String requestListName = request.listName();

        if(requestListName == null || requestListName.isBlank()){
            requestListName = list.getListName();
        }

        if(!requestListName.equals(list.getListName())){
            if(comparisonListRepository.existsByUser_IdAndListName(userId, requestListName, listId)){
                throw CustomException.forField(
                        ErrorCode.DUPLICATE_RESOURCE, "listName", "다른 비교목록과 같은 이름은 사용할 수 없습니다."
                );
            }
        }

        if(requestListName.length() > 100){
            throw CustomException.forField(
                    ErrorCode.INVALID_REQUEST, "listName", "비교목록명은 100글자를 넘을 수 없습니다."
            );
        }

        var basis = request.basis();

        BigDecimal requestValue = basis == null || basis.value() == null
                ? list.getBasisValue() : basis.value();

        Unit requestUnit = basis == null || basis.unit() == null
                ? list.getBasisUnit() : basis.unit();

        list.setComparisonList(requestListName, requestValue, requestUnit);
        list.touch();

        try {
            comparisonListRepository.saveAndFlush(list); // 바로 저장
        } catch (DataIntegrityViolationException e){
            if(e.getCause() instanceof ConstraintViolationException cve
                    && "uq_comparison_lists_user_name".equals(cve.getConstraintName())){ // 목록명 중복 조건 위반 했을 때
                throw CustomException.forField(
                        ErrorCode.DUPLICATE_RESOURCE, "listName", "다른 비교목록과 같은 이름은 사용할 수 없습니다."
                );
            }
            throw e; // 목록명 중복 외의 DB 제약 위반은 원래 예외를 다시 던짐
        }

        List<NutrientResponse> nutrients = updateNutrients(list, request.nutrients());

        return new SetComparisonListResponse(
                list.getListName(),
                new BasisResponse(list.getBasisValue(), list.getBasisUnit()),
                nutrients
        );
    }

    private List<NutrientResponse> updateNutrients(ComparisonList list, List<NutrientResponse> requested) {
        List<ComparisonListNutrient> existing =
                comparisonListNutrientRepository.findByComparisonList_IdOrderByDisplayOrder(list.getId());

        if (requested == null) {
            return existing.stream()
                    .map(item -> new NutrientResponse(
                            NutrientCode.fromCode(item.getId().getNutrientCode()),
                            item.getPriority(),
                            item.getDirection()))
                    .toList();
        }

        if (requested.isEmpty()) {
            var selections = list.getUser().selectionsInOrder();
            if (selections.size() != 2) {
                throw new CustomException(
                        ErrorCode.UNPROCESSABLE_ENTITY,
                        Map.of("reason", "ONBOARDING_NUTRIENTS_REQUIRED")
                );
            }
            requested = selections.stream()
                    .map(item -> new NutrientResponse(item.nutrientCode(), item.priority(), item.direction()))
                    .toList();
        }

        Set<NutrientCode> seen = EnumSet.noneOf(NutrientCode.class);
        for (int index = 0; index < requested.size(); index++) {
            NutrientResponse item = requested.get(index);
            if (item.nutrientCode() == null || item.priority() == null || item.direction() == null) {
                throw CustomException.forField(
                        ErrorCode.INVALID_REQUEST,
                        "nutrients[" + index + "]",
                        "영양성분 코드, 중요도, 선호 방향은 필수입니다."
                );
            }
            if (!seen.add(item.nutrientCode())) {
                throw CustomException.forField(
                        ErrorCode.INVALID_REQUEST, "nutrients", "영양성분을 중복 설정할 수 없습니다."
                );
            }
        }

        Map<NutrientCode, ComparisonListNutrient> existingByCode = new HashMap<>();
        for (ComparisonListNutrient item : existing) {
            existingByCode.put(NutrientCode.fromCode(item.getId().getNutrientCode()), item);
        }

        short displayOrder = 1;
        for (NutrientResponse item : requested) {
            ComparisonListNutrient saved = existingByCode.remove(item.nutrientCode());
            if (saved == null) {
                comparisonListNutrientRepository.save(ComparisonListNutrient.createLocal(
                        list, item.nutrientCode(), item.priority(), item.direction(), displayOrder
                ));
            } else {
                saved.updateSelection(item.priority(), item.direction(), displayOrder);
            }
            displayOrder++;
        }

        comparisonListNutrientRepository.deleteAll(existingByCode.values());
        return requested;
    }
}
