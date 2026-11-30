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

서버는 Google 공개 키로 서명을 검증하고 발급자, 대상 클라이언트, 만료 시간, 이메일 인증 여부를 확인합니다. 첫 로그인은 Google의 고유 식별자 `sub`로 계정을 생성합니다. 이후 Google 이메일이나 프로필 이름이 달라져도 같은 NutriPick 계정으로 로그인하며 기존 프로필을 유지합니다. 해당 이메일을 다른 계정이 사용하면 자동 연결을 막고 `409 DUPLICATE_RESOURCE`를 반환합니다. 이전에 Google 계정이 연결됐지만 NutriPick 이메일 인증이 완료되지 않은 계정에는 세션을 발급하지 않고 `403 FORBIDDEN`과 `details.reason = EMAIL_VERIFICATION_REQUIRED`를 반환합니다. 유효하지 않은 토큰은 `401 UNAUTHORIZED`로 처리합니다. [Google ID 토큰 검증 안내](https://developers.google.com/identity/gsi/web/guides/verify-google-id-token)

기존 PostgreSQL 배포에서는 `schema-postgresql.sql`의 `uq_users_google_id` 고유 인덱스를 적용합니다. 이전 데이터에 동일한 Google 식별자가 여러 번 저장돼 있다면 해당 계정을 확인한 뒤 인덱스를 적용해야 합니다.
