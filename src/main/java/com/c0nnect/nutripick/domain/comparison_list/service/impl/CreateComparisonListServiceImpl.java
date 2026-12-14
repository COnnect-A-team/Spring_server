package com.c0nnect.nutripick.domain.comparison_list.service.impl;

import com.c0nnect.nutripick.domain.comparison_list.dto.reqeust.CreateComparisonListRequest;
import com.c0nnect.nutripick.domain.comparison_list.dto.response.CreateComparisonListResponse;
import com.c0nnect.nutripick.domain.comparison_list.entity.ComparisonList;
import com.c0nnect.nutripick.domain.comparison_list.entity.ListNutrient.ComparisonListNutrient;
import com.c0nnect.nutripick.domain.comparison_list.model.NutrientCode;
import com.c0nnect.nutripick.domain.comparison_list.repository.ComparisonListNutrientRepository;
import com.c0nnect.nutripick.domain.comparison_list.repository.ComparisonListRepository;
import com.c0nnect.nutripick.domain.comparison_list.service.ComparisonListService;
import com.c0nnect.nutripick.domain.user.entity.User;
import com.c0nnect.nutripick.domain.user.model.NutrientSelection;
import com.c0nnect.nutripick.domain.user.repository.UserRepository;
import com.c0nnect.nutripick.global.error.CustomException;
import com.c0nnect.nutripick.global.error.ErrorCode;
import org.hibernate.exception.ConstraintViolationException;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
@RequiredArgsConstructor
public class CreateComparisonListServiceImpl implements ComparisonListService {
    private final ComparisonListRepository comparisonListRepository;
    private final ComparisonListNutrientRepository comparisonListNutrientRepository;
    private final UserRepository userRepository;

    @Transactional
    public CreateComparisonListResponse createComparisonList(
            Long userId, CreateComparisonListRequest request
    ) {
        User user = userRepository.findForUpdateById(userId)
                .orElseThrow(() -> new CustomException(
                        ErrorCode.NOT_FOUND, Map.of("reason","USER_NOT_FOUND")
                ));

        long listCount = comparisonListRepository.countByUser_Id(userId);

        if(listCount >= 10){
            throw new CustomException(ErrorCode.COMPARISON_LIST_LIMIT_EXCEEDED);
        }

        String listName = request.listName();

        if (listName == null || listName.isBlank()) { //비교목록명이 비어있을때 자동으로 비교목록 이름 지어줌
            int num = 1;
            listName = "비교 목록 " + num;

            while (comparisonListRepository.existsByUser_IdAndListName(userId, listName)) {
                num++;
                listName = "비교 목록 " + num;
            }
        }

        if(listName.length() > 100){
            throw CustomException.forField(
                    ErrorCode.INVALID_REQUEST, "listName", "비교목록명은 100글자를 넘을 수 없습니다."
            );
        }

        if (comparisonListRepository.existsByUser_IdAndListName(userId, listName)) { //비교목록명이 중복일때
                throw CustomException.forField(
                        ErrorCode.DUPLICATE_RESOURCE, "listName", "다른 비교목록과 같은 이름은 사용할 수 없습니다."
            );
        }

        List<CreateComparisonListRequest.NutrientRequest> nutrients = request.nutrients(); // 비교목록 관심 영양성분 리스트

        if (nutrients == null || nutrients.isEmpty()) { // 비교목록 관심 영양성분이 비어있으면 온보딩 값을 받아서 nutrients에 집어넣음
            List<NutrientSelection> selections = user.selectionsInOrder(); // 온보딩을 받아옴

            if(selections.size() != 2){ // 온보딩 리스트가 2개가 아니라면
                throw new CustomException(
                        ErrorCode.UNPROCESSABLE_ENTITY, Map.of("reason", "ONBOARDING_NUTRIENTS_REQUIRED")
                );
            }

            nutrients = new ArrayList<>();

            for (NutrientSelection selection : selections) { // 온보딩을 집어넣음
                nutrients.add(
                        new CreateComparisonListRequest.NutrientRequest(
                                selection.nutrientCode(),
                                selection.priority(),
                                selection.direction()
                        )
                );
            }

        }

        Set<NutrientCode> seen = EnumSet.noneOf(NutrientCode.class); //영양성분코드만 담을수 있는 빈 세트

        for (CreateComparisonListRequest.NutrientRequest nutrient : nutrients) {
            if (!seen.add(nutrient.nutrientCode())) { // 없으면 세트에 추가하고 있으면 false 반환
                    throw CustomException.forField(
                            ErrorCode.INVALID_REQUEST, "nutrients", "그룹 관심 영양소는 영양성분을 중복 설정할 수 없습니다."
                );
            }
        }

        ComparisonList list =
                ComparisonList.createLocal(
                        user,
                        listName,
                        request.basis().value(),
                        request.basis().unit()
                );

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

        List<CreateComparisonListResponse.NutrientResponse> nutrientResponses = new ArrayList<>(); // 관심 영양성분 응답 리스트

        for(short i = 0; i < nutrients.size(); i++){ // 비교목록 관심 영양성분 개수 만큼 실행됨
            ComparisonListNutrient listNutrient =
                    ComparisonListNutrient.createLocal(
                            list,
                            nutrients.get(i).nutrientCode(),
                            nutrients.get(i).priority(),
                            nutrients.get(i).direction(),
                            (short) (i+1) // 표시 순서
                    );

            comparisonListNutrientRepository.save(listNutrient); // 리스트별 관심영양성분 하나 저장

            nutrientResponses.add(new CreateComparisonListResponse.NutrientResponse( // 관심 영양성분 리스트에 추가
                    nutrients.get(i).nutrientCode().code(), // 영양성분 코드를 소문자로 변환
                    listNutrient.getPriority(),
                    listNutrient.getDirection()
            ));
        }

        return new CreateComparisonListResponse(
                list.getId(),
                listName,
                new CreateComparisonListResponse.BasisResponse(list.getBasisValue(), list.getBasisUnit()),
                nutrientResponses
        );
    }
}
