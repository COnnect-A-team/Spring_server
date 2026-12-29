# NutriPick Server

NutriPick 서버 프로젝트입니다. Spring Boot 애플리케이션은 로컬에서 실행하고, PostgreSQL·Redis·Mailpit은 Docker로 실행합니다.

Google 로그인은 ID 토큰으로 NutriPick 세션을 발급합니다. [Google 로그인 요청·응답 및 환경 설정](docs/auth/google-login.md)

## 준비물

- Java 21
- Docker Desktop

## 로컬 서버 실행

프로젝트 루트 폴더에서 아래 순서로 실행합니다.

### 1. PostgreSQL·Redis·Mailpit 실행

Docker Desktop을 실행한 뒤 다음 명령어를 입력합니다.

```bash
docker compose up -d
docker compose ps
```

`docker compose ps`에서 `postgres`, `redis`, `mailpit` 서비스가 모두 실행 중인지 확인합니다. Mailpit은 로컬에서 보낸 테스트 메일을 웹 메일함에 모아 줍니다.

### 2. 로컬 설정 파일 만들기

최초 한 번만 예시 파일을 복사합니다.

```bash
cp src/main/resources/application-local.example.yaml src/main/resources/application-local.yaml
```

`src/main/resources/application-local.yaml`을 열어 다음 값이 Docker 설정과 맞는지 확인합니다.

| 설정 | 값 |
| --- | --- |
| PostgreSQL URL | `jdbc:postgresql://localhost:5433/nutripick` |
| PostgreSQL 사용자 | `nutripick` |
| PostgreSQL 비밀번호 | `nutripick-local` |
| Redis 호스트 | `localhost` |
| Redis 포트 | `6330` |

이 로컬 설정 파일은 개인용이며 Git에 커밋하지 않습니다. 예시 파일은 팀 공통 설정이므로 커밋합니다.

### 3. 인증과 메일 설정

JWT 서명 키는 Base64로 인코딩한 32바이트 이상의 난수를 사용합니다. 로컬에서 처음 실행할 때 다음 명령으로 설정할 수 있습니다. 배포 환경에서는 모든 서버 인스턴스와 재시작 사이에 같은 키를 사용하도록 시크릿으로 관리합니다.

```bash
export NUTRIPICK_JWT_SECRET="$(openssl rand -base64 32)"
```

Spring Boot를 실행할 터미널에서 로컬 Mailpit의 SMTP 주소와 테스트 발신 주소를 설정합니다. Mailpit을 사용할 때는 외부 SMTP 계정이나 비밀번호가 필요 없습니다.

```bash
export SPRING_MAIL_HOST=127.0.0.1
export SPRING_MAIL_PORT=1025
export NUTRIPICK_MAIL_FROM=no-reply@nutripick.test
```

테스트 메일은 [Mailpit 웹 메일함](http://127.0.0.1:8025)에서 확인합니다. 배포 환경에서는 기존 SMTP 설정을 사용합니다. 인증이 필요하면 `SPRING_MAIL_USERNAME`, `SPRING_MAIL_PASSWORD`와 해당 제공자의 `spring.mail.properties`를 설정합니다.

같은 메일 설정으로 자체 계정의 비밀번호를 재설정할 수 있습니다. 비밀번호 변경이 저장되면 모든 기기에서 다시 로그인해야 합니다. [비밀번호 재설정 API](docs/auth/password-reset.md)

### 4. Spring Boot 서버 실행

```bash
./gradlew bootRun --args='--spring.profiles.active=local'
```

로그에 `Started NutripickApplication`이 표시되면 서버가 실행된 것입니다. 서버를 종료할 때는 터미널에서 `Ctrl + C`를 누릅니다.

## Swagger UI에서 API 호출

1. [로컬 서버 실행](#로컬-서버-실행) 순서대로 `local` 프로필에서 서버를 시작합니다.
2. 브라우저에서 [Swagger UI](http://localhost:8080/swagger-ui.html)를 엽니다. [OpenAPI JSON](http://localhost:8080/v3/api-docs)에서도 명세를 확인할 수 있습니다.
3. `POST /api/v1/auth/login`에서 **Try it out**을 누릅니다. 이메일 인증을 마친 계정의 `email`과 `password`를 입력하고 **Execute**를 누른 뒤 응답의 `accessToken` 값을 복사합니다. 계정이 없으면 [Mailpit으로 로컬 회원가입 테스트](#mailpit으로-로컬-회원가입-테스트) 순서대로 가입합니다.
4. 화면 위쪽의 **Authorize**를 눌러 `bearerAuth` 입력란에 `accessToken` 값만 붙여 넣고 **Authorize**를 누릅니다. Swagger UI가 보호 API 요청에 `Authorization: Bearer <token>` 헤더를 추가합니다.
5. `POST /api/v1/comparison-lists`에서 **Try it out**을 누르고 아래 JSON을 입력한 뒤 **Execute**를 누릅니다. `201 Created`와 응답의 `listId`를 확인합니다.

```json
{
  "basis": {"value": 100, "unit": "g"},
  "nutrients": [
    {"nutrientCode": "protein", "priority": "HIGH", "direction": "HIGHER"}
  ]
}
```

예시처럼 `nutrients`를 직접 보내면 온보딩 영양소를 저장하기 전에도 비교 목록을 생성할 수 있습니다. 토큰 없이 보호 API를 호출하면 `401 UNAUTHORIZED`를 반환합니다.

## 인증 API

### Mailpit으로 로컬 회원가입 테스트

로컬 서버를 실행한 뒤 [Swagger UI](http://localhost:8080/swagger-ui.html)에서 아래 API를 하나씩 열어 **Try it out**으로 요청을 보냅니다. 세 요청에는 아직 가입하지 않은 같은 테스트 이메일을 사용합니다. 예시는 `signup-test@example.com`입니다.

1. `POST /api/v1/auth/email-verification/send`에 `email`을 보냅니다. `200 OK`와 `{"sent":true}`를 확인합니다.
2. [Mailpit 웹 메일함](http://127.0.0.1:8025)에서 해당 주소로 온 최신 메일을 열어 6자리 인증번호를 복사합니다.
3. `POST /api/v1/auth/email-verification/confirm`에 같은 `email`과 인증번호를 문자열 `token`으로 보냅니다. 성공 응답의 `signupToken`을 복사합니다.
4. `POST /api/v1/auth/signup`에 같은 `email`, 8~20자 `password`, `name`, 응답에서 복사한 `signupToken`을 보냅니다. `201 Created`와 `emailVerified: true`를 확인합니다.

### 인증 엔드포인트

| 순서 | 메서드와 경로 | 요청 및 결과 |
| --- | --- | --- |
| 1 | `POST /api/v1/auth/email-verification/send` | `{"email":"user@example.com"}`을 보내면 가입 여부와 관계없이 인증번호를 메일로 발송하고 `200 {"sent":true}`를 반환합니다. |
| 2 | `POST /api/v1/auth/email-verification/confirm` | `email`과 메일로 받은 6자리 문자열 `token`을 보냅니다. 성공하면 `email`, `emailVerified: true`, 일회용 `signupToken`을 반환합니다. |
| 3 | `POST /api/v1/auth/signup` | `email`, `password`, `name`, `signupToken`을 보냅니다. 서버가 토큰과 이메일을 확인한 뒤 계정을 저장합니다. 성공 응답은 `201`이며 `userId`, `email`, `emailVerified: true`, `requiresEmailVerification: false`를 반환합니다. |
| 4 | `POST /api/v1/auth/login` | `email`, `password`로 로그인합니다. `accessToken`, `refreshToken`, `expiresIn`(초), `user`를 반환합니다. |
| 5 | `GET /api/v1/users/me` | Access Token에 담긴 사용자 ID로 본인의 계정 정보를 조회합니다. |
| 6 | `POST /api/v1/auth/refresh` | JSON 본문에 `refreshToken`을 보내면 새 `accessToken`, `refreshToken`, `expiresIn`(초)을 반환합니다. |

POST 요청의 본문은 JSON입니다. 이메일의 `@` 앞부분은 대소문자를 구분하고, 도메인은 대소문자를 구분하지 않습니다.

인증번호는 이메일별로 10분 동안 유효하고 재발송 간격은 60초입니다. 한 번호를 5회 잘못 입력하면 새 번호를 받아야 합니다. 인증번호를 확인하면 해당 이메일의 가입에 한 번만 사용할 수 있는 `signupToken`이 발급되며 유효기간은 10분입니다.

인증번호 발송 요청은 접속 IP별로 첫 요청부터 10분 동안 기본 10회까지 허용합니다. 수신 이메일을 바꾸거나 같은 이메일의 재발송 대기 중에 요청해도 횟수에 포함됩니다. 요청자 한도를 초과하거나 같은 이메일로 60초 안에 다시 요청하면 메일을 발송하기 전에 `429 EMAIL_VERIFICATION_RATE_LIMITED`를 반환합니다. 요청자 한도는 `NUTRIPICK_MAIL_SEND_LIMIT_PER_10_MINUTES`로 조정할 수 있습니다.

IP는 서블릿이 제공하는 접속 주소를 사용합니다. 프록시 뒤에서 운영할 때는 신뢰하는 프록시가 전달한 클라이언트 IP만 서블릿에 반영되도록 서버를 설정해야 합니다. 서버에 프록시 주소만 보이면 해당 프록시를 지나는 사용자들이 한도를 공유합니다.

인증번호 확인 응답의 `emailVerified: true`는 메일함 소유를 확인했다는 뜻입니다. 계정은 마지막 가입 요청에서 저장됩니다. 이미 가입한 이메일은 유효한 `signupToken`을 제시한 뒤에만 `409 DUPLICATE_RESOURCE`와 `details.fieldErrors`의 `email` 안내를 받습니다. 가입 토큰은 DB 저장 전에 원자적으로 예약되고, 가입 트랜잭션이 커밋되면 폐기됩니다. 롤백이 확인되면 최초 10분 유효기간 내에서 같은 토큰으로 재시도할 수 있고, 동시에 들어온 같은 토큰의 요청은 거부됩니다. 만료되었거나 이미 사용됐거나 예약 중이거나 이메일과 맞지 않으면 `400`과 `details.reason: EMAIL_VERIFICATION_REQUIRED`를 반환하므로 새 인증번호부터 요청합니다.

이전 버전에서 가입하고 인증을 끝내지 못한 자체 계정은 새 인증번호를 받은 뒤 기존 비밀번호로 가입을 마칠 수 있습니다. 이때 기존 사용자 ID와 계정 정보가 유지됩니다.

Access Token은 1시간 동안 유효한 JWT이고, Refresh Token은 Redis에 14일 동안 보관합니다. 로그인 응답의 `accessToken` 값으로 보호 API를 호출합니다.

```bash
curl -H "Authorization: Bearer ${ACCESS_TOKEN}" http://localhost:8080/api/v1/users/me
```

재발급 요청에는 `Authorization` 헤더를 생략하고 가장 최근에 받은 Refresh Token을 보냅니다.

```http
POST /api/v1/auth/refresh
Content-Type: application/json

{"refreshToken": "<로그인 또는 직전 재발급에서 받은 값>"}
```

성공하면 `200`과 `{"accessToken":"…","refreshToken":"…","expiresIn":3600}`을 반환합니다. 클라이언트는 두 토큰을 함께 교체합니다. 서버는 사용한 Refresh Token을 즉시 폐기합니다. 새 Refresh Token의 만료 시각은 최초 로그인 시점으로부터 14일 후입니다. 같은 토큰으로 동시에 요청하면 한 건만 성공하므로, 여러 API 호출에서 재발급이 필요할 때는 하나의 재발급 요청 결과를 공유합니다.

본문에 토큰이 없거나 공백이면 `400 INVALID_REQUEST`, 만료되거나 이미 사용한 토큰이면 `401 UNAUTHORIZED`, Redis를 사용할 수 없으면 `503 SERVICE_UNAVAILABLE`을 반환합니다.

현재 기기의 로그인 세션을 종료하려면 [로그아웃 API](docs/auth/logout.md)에 Access Token과 가장 최근에 받은 Refresh Token을 보냅니다.

보안 설정은 회원가입, 이메일 인증, 자체 로그인, 토큰 재발급과 명세에 정의된 Google 로그인 및 비밀번호 재설정 경로의 POST 요청에 익명 접근을 허용합니다. Swagger UI와 OpenAPI 문서는 `local` 프로필에서만 활성화되며 로그인 없이 열 수 있습니다. 그 밖의 경로는 기본적으로 인증을 요구합니다.

보호 API는 유효한 Access Token이 없거나 계정이 삭제됐거나 토큰의 세션 버전이 계정과 다르면 `401 UNAUTHORIZED`를 반환합니다. DB 장애로 세션 버전을 확인할 수 없으면 `503 SERVICE_UNAVAILABLE`를 반환합니다. 이 경우 클라이언트는 보관한 토큰을 유지하고 잠시 후 같은 요청을 재시도할 수 있습니다. 인증된 사용자가 필요한 권한을 갖지 못하면 `403 FORBIDDEN`을 반환합니다. 자체 로그인에서는 자격 증명이 일치하지만 이메일이 미인증인 경우에도 403을 반환합니다.

## 사용자 API

네 API 모두 로그인 또는 재발급으로 받은 Access Token을 요구합니다. 서버는 토큰으로 조회·수정할 계정을 결정합니다.

| 메서드와 경로 | 요청과 응답 |
| --- | --- |
| `GET /api/v1/users/me` | 계정의 `id`, `email`, `name`, `emailVerified`, `tutorialCompleted`를 반환합니다. |
| `PATCH /api/v1/users/me/name` | `{"name":"새 이름"}`을 보내면 저장된 이름을 같은 형태로 반환합니다. |
| `GET /api/v1/users/me/onboarding` | 현재 이름, 튜토리얼 완료 여부, 선택 순서대로 정렬한 관심 영양소를 반환합니다. 첫 저장 전 목록은 `[]`입니다. |
| `PUT /api/v1/users/me/onboarding` | 아래 본문으로 이름, 튜토리얼 상태, 관심 영양소를 한 번에 저장하고 저장된 값을 반환합니다. |

```json
{
  "name": "뉴트리",
  "tutorialCompleted": true,
  "nutrientPreferences": [
    {"nutrientCode": "protein", "priority": "HIGH", "direction": "HIGHER", "selectionOrder": 1},
    {"nutrientCode": "sugar", "priority": "NORMAL", "direction": "LOWER", "selectionOrder": 2}
  ]
}
```

이름은 공백만으로 구성할 수 없고 최대 100자입니다. 영양소 코드는 앞뒤 공백을 제거하고 소문자로 저장하며 최대 50자입니다. 우선순위는 `LOW`, `NORMAL`, `HIGH` 중 하나이며 생략하면 `NORMAL`입니다. 방향은 `HIGHER`와 `LOWER`를 지원합니다.

잘못된 요청 필드에는 `400 INVALID_REQUEST`를 반환합니다. 온보딩에는 서로 다른 영양소 두 개를 순서 1과 2로 저장해야 합니다. 개수, 중복 또는 순서가 이 조건에 맞지 않으면 `422 UNPROCESSABLE_ENTITY`를 반환하며 기존 값이 유지됩니다.

## 테스트

테스트는 개인 로컬 설정 파일이나 Docker DB 없이 H2 메모리 데이터베이스를 사용합니다.

```bash
./gradlew test
```

인증번호와 가입 토큰의 일회성·만료·동시 사용, Refresh Token 동시 교체와 만료 시각 보존까지 검증하려면 로컬 Redis를 실행하고 포트를 지정합니다.

```bash
docker compose up -d redis
NUTRIPICK_TEST_REDIS_PORT=6330 ./gradlew test --tests '*VerificationCodeStoreRedisTest' --tests '*RefreshTokenStoreRedisTest' --rerun-tasks
```

## Docker 종료

컨테이너만 종료하려면 다음을 실행합니다.

```bash
docker compose down
```

PostgreSQL 데이터는 Docker 볼륨에 유지됩니다. `docker compose down -v`는 저장된 DB 데이터도 삭제하므로 필요한 데이터가 있을 때는 사용하지 마세요.
