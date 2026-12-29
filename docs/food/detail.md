# 식품 상세 조회

## 요청

`GET /api/v1/foods/{foodId}`

- 인증: `Authorization: Bearer {accessToken}`
- `foodId`: 1 이상의 정수 식품 ID

## 성공 응답

`200 OK`

```json
{
  "foodId": 1,
  "foodName": "테스트 식품",
  "manufacturerName": "제조사",
  "foodCategory": "식품 분류",
  "imageUrl": null,
  "basis": {
    "value": 100,
    "unit": "g"
  },
  "servingText": "1개",
  "nutrients": {
    "energy": 120,
    "carbohydrate": 11,
    "protein": 3,
    "fat": 4,
    "sugar": 0,
    "sodium": 5,
    "saturatedFat": 1,
    "transFat": 0,
    "cholesterol": 2,
    "calcium": 6,
    "dietaryFiber": 7
  },
  "missingStatus": "NONE",
  "isFavorite": true
}
```

- 기준량, 기준 단위, 제공량 설명 및 영양성분은 DB의 원본 값을 반환하며 환산하지 않습니다.
- 원본 단위는 g, mL 외의 값도 포함할 수 있습니다.
- 확인되지 않은 값은 `null`이고 실제 0은 그대로 반환합니다.
- `missingStatus`는 `NONE`, `PARTIAL`, `ALL` 중 하나입니다.
- 영양정보 행이 없으면 `basis`와 `nutrients`의 각 필드, `servingText`는 `null`이며 `missingStatus`는 `ALL`입니다.
- `isFavorite`는 현재 사용자의 즐겨찾기 상태입니다.
- 이미지 저장·조회 기능이 구현되기 전까지 `imageUrl`은 `null`입니다.

## 오류 응답

| HTTP 상태 | code | 발생 조건 |
| --- | --- | --- |
| 400 | INVALID_REQUEST | 식품 ID가 1 미만이거나 정수 형식이 아님 |
| 401 | UNAUTHORIZED | 인증 토큰이 없거나 유효하지 않음 |
| 404 | NOT_FOUND | 식품을 찾을 수 없음 |

## 테스트

```bash
./gradlew test --tests '*FoodDetailApiIntegrationTest'
```

이 문서는 현재 구현의 요청과 응답을 정리한 것입니다. FOOD-02 명세서의 세부 JSON 필드 일치 여부는 리뷰에서 확인해야 합니다.
