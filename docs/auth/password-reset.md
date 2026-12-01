# 비밀번호 재설정

인증을 마친 이메일과 비밀번호로 가입한 사용자가 로그인 전에 비밀번호를 재설정할 수 있습니다. 두 요청 모두 JSON을 사용합니다.

## 1. 메일 요청

`POST /api/v1/auth/password-reset/request`

```json
{"email":"member@example.com"}
```

메일 서버가 안내 메일을 수락하면 `200 {"sent":true}`를 반환합니다. 인증된 자체 계정에는 10분 동안 사용할 수 있는 재설정 토큰을 보냅니다. 가입 이력이 없거나 Google 전용·미인증 계정인 경우에는 재설정할 수 있는 자체 계정이 없다는 안내만 메일로 보냅니다. 공개 응답은 같습니다.

같은 주소로는 60초에 한 번, 같은 접속 IP로는 첫 요청부터 10분간 기본 10회까지 요청할 수 있습니다. IP 한도는 `NUTRIPICK_MAIL_SEND_LIMIT_PER_10_MINUTES`로 조정할 수 있으며 이메일 인증번호 발송 횟수와 별도로 집계합니다. 프록시 환경에서는 서버가 신뢰할 수 있는 프록시를 통해 실제 접속 IP를 받도록 설정합니다. SMTP 호스트와 발신 주소는 회원가입 이메일 인증 설정을 함께 사용합니다.

| HTTP | 오류 코드 | 상황 |
| --- | --- | --- |
| 400 | `INVALID_REQUEST` | 이메일 형식 오류 |
| 429 | `RATE_LIMIT_EXCEEDED` | 이메일 또는 IP 요청 한도 초과 |
| 500 | `EMAIL_SEND_FAILED` | SMTP 설정 누락 또는 발송 실패 |
| 503 | `SERVICE_UNAVAILABLE` | Redis 사용 불가 |

## 2. 새 비밀번호 저장

`POST /api/v1/auth/password-reset/confirm`

```json
{"email":"member@example.com","token":"<메일에 포함된 토큰>","newPassword":"new-password123"}
```

성공하면 `200 {"reset":true}`를 반환합니다. 새 비밀번호는 회원가입과 동일하게 8~20자여야 합니다. 비밀번호 변경이 저장되는 즉시 해당 계정의 모든 기기에서 기존 세션이 종료됩니다. 이전 Access Token으로 보호 API를 호출하거나 이전 Refresh Token으로 재발급을 요청하면 `401 UNAUTHORIZED`가 반환됩니다. 클라이언트는 두 토큰을 지우고 새 비밀번호로 다시 로그인해야 합니다. 메일 발송이나 토큰 확인 단계에서 실패하거나 DB 변경이 롤백되면 기존 세션은 유지됩니다.

| HTTP | 오류 코드 | 상황 |
| --- | --- | --- |
| 400 | `INVALID_REQUEST` | 이메일·토큰 형식 또는 비밀번호 길이 오류 |
| 410 | `PASSWORD_RESET_TOKEN_EXPIRED` | 이메일과 토큰 불일치, 만료·교체·사용된 토큰 또는 기존 비밀번호 변경 |
| 404 | `NOT_FOUND` | 발송받은 토큰이 일치하지만 계정이 삭제되었거나 더 이상 자체 비밀번호를 재설정할 수 없음 |
| 503 | `SERVICE_UNAVAILABLE` | Redis 사용 불가 |

새 토큰은 메일 발송이 성공한 후 기존 토큰을 교체합니다. 발송 실패 시 기존 토큰은 만료 시각까지 사용할 수 있고, 재요청은 60초 뒤에 가능합니다. Redis에는 토큰과 계정의 현재 자격 증명을 연결한 HMAC을 보관합니다. 계정 행을 잠근 상태에서 토큰을 확인하고 비밀번호를 변경한 뒤, DB 커밋이 끝나면 사용한 토큰을 삭제합니다.

## 기존 서버에 적용

배포 전 PostgreSQL에 `schema-postgresql.sql`의 `users.session_version BIGINT NOT NULL DEFAULT 0` 컬럼을 추가합니다. AUTH-08은 같은 DB 트랜잭션에서 `users.password_hash`를 갱신하고 `users.session_version`을 1 증가시킵니다. 이전 형식의 Access Token은 계정이 존재하고 세션 버전이 0일 때 사용할 수 있습니다. 보호 API와 토큰 재발급을 처리하는 모든 인스턴스를 새 버전으로 교체한 후 이 정책을 적용합니다.
