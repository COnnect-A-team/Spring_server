# 로그아웃

`POST /api/v1/auth/logout`은 로그인한 사용자의 현재 Refresh Token 한 개를 폐기합니다.

```http
POST /api/v1/auth/logout
Authorization: Bearer <accessToken>
Content-Type: application/json

{"refreshToken":"<현재 기기에 저장한 최신 Refresh Token>"}
```

성공하면 `200 OK`와 `{"success":true}`를 반환합니다. 클라이언트는 저장한 두 토큰을 삭제합니다. 이미 발급한 Access Token은 만료 시각까지 유효합니다. 같은 계정으로 로그인한 다른 기기의 세션은 유지됩니다. [비밀번호 재설정](password-reset.md)에 성공하면 해당 계정의 모든 기기에서 기존 Access Token과 Refresh Token이 즉시 무효화됩니다.

Access Token이 없거나 유효하지 않은 경우, 또는 Refresh Token이 만료·폐기되었거나 다른 사용자 소유인 경우 `401 UNAUTHORIZED`를 반환합니다. 본문에서 `refreshToken`을 누락하면 `400 INVALID_REQUEST`입니다.

재발급과 로그아웃이 겹치면 먼저 처리된 요청이 토큰을 소비합니다. 재발급이 먼저 성공했다면 응답에 담긴 최신 Refresh Token으로 로그아웃합니다.
