# Google 로그인

클라이언트는 Google Identity Services 또는 모바일 SDK에서 받은 ID 토큰을 HTTPS로 보냅니다. 서버에는 토큰의 대상이 되는 OAuth 웹 클라이언트 ID를 `NUTRIPICK_GOOGLE_CLIENT_ID`로 설정합니다. 설정이 비어 있으면 Google 로그인 요청에 `503 SERVICE_UNAVAILABLE`를 반환합니다.

## 요청

`POST /api/v1/auth/google` · `Content-Type: application/json`

```json
{"idToken":"<Google ID 토큰>"}
```

## 응답

```json
{
  "accessToken": "<NutriPick Access Token>",
  "refreshToken": "<NutriPick Refresh Token>",
  "expiresIn": 3600,
  "user": {
    "id": 1,
    "email": "user@gmail.com",
    "name": "사용자",
    "emailVerified": true,
    "tutorialCompleted": false
  }
}
```

서버는 Google 공개 키로 서명, 발급자, 대상 클라이언트, 만료 시각과 `email_verified`를 확인합니다. 신규 자동 가입은 Google이 메일함을 관리하는 주소에 허용합니다. Gmail은 이메일 도메인이 `gmail.com`인 경우, Google Workspace는 서명된 ID 토큰에 값이 있는 `hd` 클레임이 포함된 경우입니다. 그 외 주소는 NutriPick 이메일 인증을 거쳐 자체 회원가입할 수 있습니다. 이미 Google 계정이 연결된 사용자는 고유 식별자 `sub`로 로그인하며 기존 프로필을 유지합니다. [Google ID 토큰 검증 안내](https://developers.google.com/identity/gsi/web/guides/verify-google-id-token)

| HTTP | 코드 | 프론트엔드 처리 |
| --- | --- | --- |
| 400 | `INVALID_REQUEST` | 필수 요청 필드 `idToken`과 본문 형식을 확인합니다. |
| 401 | `UNAUTHORIZED` | Google ID 토큰이 유효하지 않습니다. 새로운 ID 토큰을 받아 로그인합니다. |
| 403 | `FORBIDDEN` | 신규 Google 가입이 제한된 외부 주소는 `details.reason = GOOGLE_EMAIL_VERIFICATION_REQUIRED`입니다. 자체 회원가입을 안내합니다. 기존 Google 연결 계정이 NutriPick에서 이메일 미인증 상태이면 `EMAIL_VERIFICATION_REQUIRED`입니다. |
| 409 | `DUPLICATE_RESOURCE` | 이메일을 다른 NutriPick 계정에서 사용 중이면 `details.reason = EMAIL_ALREADY_IN_USE`입니다. 기존 로그인 방식을 안내합니다. |
| 503 | `SERVICE_UNAVAILABLE` | Google 클라이언트 설정과 키 조회, Redis 사용 가능 여부를 확인합니다. |

기존 PostgreSQL 배포에서는 `schema-postgresql.sql`의 `uq_users_google_id` 고유 인덱스를 적용합니다. 이전 데이터에 동일한 Google 식별자가 여러 번 저장돼 있다면 해당 계정을 확인한 뒤 인덱스를 적용해야 합니다.
