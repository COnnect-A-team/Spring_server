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
  "nutrition": {
    "basis": {
      "value": 200,
      "unit": "mL",
      "text": "1병"
    },
    "energy": 120,
    "carbohydrate": 11,
    "protein": 5.5,
    "fat": 4,
    "sugar": 0,
    "sodium": 300,
    "saturatedFat": 1,
    "transFat": 0,
    "cholesterol": 2,
    "calcium": 6,
    "dietaryFiber": 7,
    "dailyValuePct": {
      "energy": null,
      "carbohydrate": 3.40,
      "protein": 10.00,
      "fat": 7.41,
      "sugar": 0.00,
      "sodium": 15.00,
      "saturatedFat": 6.67,
      "transFat": null,
      "cholesterol": 0.67,
      "calcium": 0.86,
      "dietaryFiber": 28.00
    },
    "missingStatus": "NONE"
  },
  "isFavorite": true
}
```

- `nutrition.basis`의 기준량, 기준 단위, 제공량 설명과 각 영양성분 함량은 DB에 저장된 원본 값을 반환합니다. 원본 단위는 g, mL 외의 값도 포함할 수 있습니다.
- `nutrition.dailyValuePct`는 [식품 등의 표시·광고에 관한 법률 시행규칙 별표 5](https://www.law.go.kr/LSW/flDownload.do?bylClsCd=110201&flSeq=171789913)의 일반 식품 표시용 공통 기준치에 대한 원본 함량의 비율입니다. 원본 기준량을 변경하지 않으며 개인별 섭취 기준을 산정하지 않습니다.
- 비율은 원본 함량을 해당 기준치로 나누어 백분율로 표시하고, 소수점 둘째 자리까지 반올림합니다. 함량의 단위는 DB 영양소별 고정 단위(나트륨·콜레스테롤·칼슘은 mg, 그 외 계산 대상은 g)를 사용합니다.
- 기준치가 없는 열량·트랜스지방, 함량이 누락되거나 음수인 성분, 기준량이 누락되거나 양수가 아닌 경우, 기준 단위가 없거나 공백인 경우의 비율은 `null`입니다. 실제 함량 0의 비율은 0입니다.
- `nutrition.missingStatus`는 원본 함량의 누락 여부에 따라 `NONE`, `PARTIAL`, `ALL` 중 하나입니다.
- 영양정보 행이 없더라도 `nutrition`, `basis`, `dailyValuePct` 객체는 유지하며, 각 값은 `null`, `missingStatus`는 `ALL`입니다.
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
