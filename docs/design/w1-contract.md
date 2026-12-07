# 게시판 고도화 W1 계약 — 데이터 모델 · 인증 · 저장소

> 2026-12-07 확정 (사람 확인 · 질문 창) · 설계 #3 · 구현 #4(로그인 · 권한) · #5(게시글 보존) · 근거 #1 · 위키 「프로젝트 사내 게시판 고도화 — 계획」
>
> 이 문서와 다르게 구현해야 하면 고치지 말고 원래 세션에 알린다.
> 「(세부)」 표시는 확정 항목을 구현할 수 있게 설계 이슈에서 채운 값이다.

## 1. 범위

| 구분 | 내용 |
|---|---|
| W1 에 하는 것 | 자체 로그인 · 로그아웃, 역할(USER · ADMIN) 식별, 비로그인 차단, 작성자만 삭제, 게시글 파일 저장 |
| W1 에 하지 않는 것 | 가입 화면, 계정 · 권한 관리 API, 비밀번호 변경 · 초기화, 로그인 실패 잠금, 계정 삭제 · 차단, 글 수정 · 검색 · 페이지 · 공지(W2), 댓글 · 첨부(W3), SSO |

- ADMIN 은 W1 에서 식별만 한다. USER 와 다른 권한은 W2 공지에서 생긴다.

## 2. 데이터 모델

### 2.1 게시글 — 테이블 `post` (V1 · #5)

테이블 이름은 지금 엔티티의 기본 이름 `post` 를 유지한다. (세부)

| 컬럼 | 형식 | 제약 |
|---|---|---|
| `id` | BIGINT identity | PK |
| `title` | VARCHAR(255) | NOT NULL |
| `content` | VARCHAR(4000) | NOT NULL |
| `author` | VARCHAR(255) | NOT NULL · 작성 시점의 표시 이름 |
| `created_at` | TIMESTAMP(6) | NOT NULL |

### 2.2 사용자 — 테이블 `users` (V2 · #4)

`user` 는 H2 예약어라 `users` 를 쓴다.

| 컬럼 | 형식 | 제약 |
|---|---|---|
| `id` | BIGINT identity | PK |
| `login_id` | VARCHAR(30) | NOT NULL · UNIQUE |
| `password_hash` | VARCHAR(100) | NOT NULL · BCrypt |
| `display_name` | VARCHAR(30) | NOT NULL |
| `role` | VARCHAR(10) | NOT NULL · `USER` 또는 `ADMIN` |
| `created_at` | TIMESTAMP(6) | NOT NULL |

V2 는 `post` 에 `author_id` BIGINT **NULL 허용** · FK → `users(id)` 도 추가한다.

- `author_id` 가 NULL 인 글은 조회만 되고 아무도 삭제하지 못한다.

### 2.3 엔티티 규칙 (세부)

| # | 규칙 | 이유 |
|---|---|---|
| 1 | `Post` 의 기존 생성자 `Post(title, content, author)` 를 남기고, `authorId` 를 받는 생성자를 더한다 | `BoardApplication`(#5 소유)과 #5 의 테스트가 #4 반영 전후에 모두 컴파일된다 |
| 2 | `Post.authorId` 는 `Long` 필드로 둔다(연관 객체 아님) | 응답에 사용자 정보가 딸려 나가지 않는다 |
| 3 | `role` 은 VARCHAR 로 매핑되게 명시한다(`@Enumerated(STRING)` 만으로 두지 않음) | `ddl-auto=validate` 에서 H2 enum 형식과 어긋날 수 있다 |

## 3. 인증 · 세션 · CSRF (#4)

| 항목 | 계약 |
|---|---|
| 방식 | Spring Security · 서버 세션 쿠키 · 공통 필터 한 곳 |
| 비밀번호 | BCrypt 해시만 저장. 응답 · 로그에 비밀번호 · 해시를 남기지 않는다 |
| 세션 | 유휴 30분 · HttpOnly · SameSite=Lax · 로그인 성공 시 세션 ID 교체 · 로그아웃 시 무효화 |
| Secure 속성 | `BOARD_COOKIE_SECURE` · 기본 `false`(로컬 HTTP) · HTTPS 환경은 `true` (세부) |
| CSRF | 켬 · 쿠키 `XSRF-TOKEN` → 요청 헤더 `X-XSRF-TOKEN` · 로그인 · 로그아웃을 포함한 모든 `POST` · `DELETE` |
| 기본 사용자 | Spring Security 의 자동 생성 계정 · 비밀번호 출력이 나오지 않게 한다 |
| 무인증 경로 | `GET /api/auth/csrf` · `POST /api/auth/login` 둘뿐. 그 밖의 `/api/**` 는 로그인 필요. PR 에 사유를 적는다(SEC-008) |

화면은 처음 열 때와 로그인 · 로그아웃 직후에 `GET /api/auth/csrf` 를 다시 호출한다.

## 4. API

### 4.1 인증

| 메서드 · 경로 | 요청 | 성공 | 실패 |
|---|---|---|---|
| `GET /api/auth/csrf` | — | 204 · `XSRF-TOKEN` 쿠키 발급 (세부) | — |
| `POST /api/auth/login` | `{loginId, password}` | 200 `{id, loginId, displayName, role}` | 400 입력 · 401 자격 증명 · 403 CSRF |
| `POST /api/auth/logout` | — | 204 | 401 비로그인 · 403 CSRF (세부) |
| `GET /api/auth/me` | — | 200 `{id, loginId, displayName, role}` | 401 |

- 없는 아이디와 틀린 비밀번호는 같은 401 응답이다.

### 4.2 게시글

게시글 응답: `{id, title, content, author, authorId, createdAt}` — `authorId` 는 null 일 수 있다.

| 메서드 · 경로 | 요청 | 성공 | 실패 |
|---|---|---|---|
| `GET /api/posts` | — | 200 목록(ID 내림차순 · 페이지 없음) | 401 |
| `GET /api/posts/count` | — | 200 `{count}` | 401 |
| `GET /api/posts/{id}` | — | 200 | 401 · 404 |
| `POST /api/posts` | `{title, content}` | 201 | 400 · 401 · 403 CSRF |
| `DELETE /api/posts/{id}` | — | 204 | 401 · 403 작성자 아님 또는 CSRF · 404 |

- `author` · `authorId` 는 서버가 로그인 사용자로 채운다. 요청에 `author` · `authorId` · `role` 을 보내도 무시한다.
- 삭제는 작성자만 한다. ADMIN 도 남의 글은 403 이다.
- `title` 은 앞뒤 공백을 지우고 저장한다(지금 동작 유지).
- CSRF 토큰이 없거나 틀리면 로그인 여부와 관계없이 403, 토큰은 맞고 비로그인이면 401. (세부)

### 4.3 입력 한도 (SEC-001)

| 필드 | 한도 |
|---|---|
| `title` | 필수 · 255자 이하 |
| `content` | 필수 · 4000자 이하 |
| 로그인 `loginId` | 필수 · 30자 이하 |
| 로그인 `password` | 필수 · 72바이트(UTF-8) 이하 — BCrypt 상한 |

### 4.4 오류 응답

본문은 `{code, message}`. 5xx 는 고정 문구와 `correlationId` 만 담는다: `{code, message, correlationId}`. 예외 메시지 · 스택 · SQL 은 내리지 않는다(SEC-015).

| 상태 | `code` (세부) | 경우 |
|---|---|---|
| 400 | `INVALID_INPUT` | 검증 실패 · 읽을 수 없는 본문 |
| 401 | `LOGIN_FAILED` | 로그인 자격 증명 불일치 |
| 401 | `AUTH_REQUIRED` | 비로그인 · 세션 만료 |
| 403 | `CSRF_INVALID` | CSRF 토큰 없음 · 불일치 |
| 403 | `FORBIDDEN` | 작성자가 아님 |
| 404 | `NOT_FOUND` | 글 없음 |
| 500 | `INTERNAL_ERROR` | 서버 오류 |

## 5. 계정 일괄 등록 파일 (#4)

운영 담당이 **레포 밖**에 두고 경로를 `BOARD_USERS_FILE` 로 준다.

### 5.1 형식 — UTF-8 JSON 배열 (세부)

```json
[
  { "loginId": "admin01", "displayName": "운영 담당", "role": "ADMIN", "passwordHash": "<BCrypt 해시>" },
  { "loginId": "user01",  "displayName": "사용자 1",  "role": "USER",  "passwordHash": "<BCrypt 해시>" }
]
```

| 필드 | 규칙 |
|---|---|
| `loginId` | 필수 · 4~30자 · 영문 소문자 · 숫자 · `.` `_` `-` (문자 범위는 세부) · 파일 안에서 중복 없음 |
| `displayName` | 필수 · 공백만은 안 됨 · 30자 이하 |
| `role` | `USER` 또는 `ADMIN` |
| `passwordHash` | BCrypt 문자열(`$2a$` · `$2b$` · `$2y$`). 평문 비밀번호는 쓰지 않는다 |

- 비밀번호 최소 길이(8자 권장)는 서버가 해시에서 확인할 수 없으므로 해시를 만드는 운영 담당의 규칙이다.
- 실제 파일과 해시는 레포 · 이슈 · PR · 채팅에 올리지 않는다. 테스트는 실행 중에 해시를 만들어 임시 파일에 쓴다.

### 5.2 적용 규칙

| 경우 | 동작 |
|---|---|
| 기동 | 파일 전체를 검증한 뒤 `loginId` 기준으로 한 번에(한 트랜잭션) 추가 · 갱신 |
| 갱신 대상 | `displayName` · `role` · `passwordHash`. 이미 저장된 글의 `author` 는 바꾸지 않는다 |
| 파일에서 빠진 계정 | W1 에서는 삭제 · 차단하지 않는다 — 계속 로그인할 수 있다 |
| 역할 변경 | 기록한다: 행위자(일괄 등록) · 대상 `users.id` · 변경 전후 역할 (SEC-007) |
| `BOARD_USERS_FILE` 없음 | 등록 없이 기동한다 (세부) |
| 파일을 못 읽음 · 형식 오류 | 아무것도 반영하지 않고 기동 실패. 오류에 해시 · 이름을 출력하지 않는다 (세부) |

파일 변경은 재기동해야 반영된다.

## 6. 저장소 · 설정 (#5)

| 키 | 용도 | 기본값 |
|---|---|---|
| `BOARD_DB_URL` | DB 접속 주소 | `jdbc:h2:file:./data/board` (실행 폴더 기준) |
| `BOARD_DB_USERNAME` | DB 사용자 | `sa` (세부) |
| `BOARD_DB_PASSWORD` | DB 비밀번호 | 비어 있음 |
| `BOARD_USERS_FILE` | 계정 일괄 등록 파일(#4) | 없음 |
| `BOARD_COOKIE_SECURE` | 쿠키 Secure(#4) | `false` |

| 항목 | 계약 |
|---|---|
| 스키마 | Flyway · `backend/src/main/resources/db/migration/` · `spring.jpa.hibernate.ddl-auto=validate` |
| 테스트 | 메모리 DB — `backend/src/test/resources/config/application.yml` (세부) |
| 시연용 환영 글 | 삭제한다. 새 저장소의 목록은 비어 있다 |
| 저장 실패 | 불완전한 게시글이 남지 않는다 |
| git | `data/` 는 올리지 않는다(`.gitignore`) |

## 7. 파일 소유 · 병행 작업

#4 · #5 는 병행한다. 서로의 브랜치를 머지하지 않는다(지침 3.2).

| 파일 | #4 | #5 |
|---|---|---|
| `Post.java` · `PostRequest.java` · `PostController.java` · `PostControllerTest.java` | 소유 | 고치지 않음 |
| 인증 · 사용자 · 오류 처리 Java(신규)와 테스트 | 소유 | — |
| `frontend/` 전부 | 소유 | 고치지 않음 |
| `db/migration/V2__auth.sql` | 소유 | — |
| `db/migration/V1__posts.sql` | — | 소유 |
| `BoardApplication.java`(환영 글 삭제) | 고치지 않음 | 소유 |
| `.gitignore` · `README.md` · 테스트 설정 · 보존 테스트(신규) | — | 소유 |
| `build.gradle` | `spring-boot-starter-security` — `starter-web` 줄 아래 | `org.flywaydb:flyway-core` — `h2` 줄 아래 |
| `application.yml` | `server` 블록 | `spring` 블록 |

| # | 규칙 |
|---|---|
| 1 | 마이그레이션 번호는 V1 = #5, V2 = #4 로 고정 |
| 2 | #5 의 테스트는 저장소 계층으로 확인한다 — API 요청 형식 · 인증에 기대지 않는다 |
| 3 | `README.md` 에는 #5 가 6장의 키 전부(#4 의 두 키 포함)와 5장 파일 위치를 적는다 |
| 4 | 의존성은 위 두 개만 추가한다. 버전은 Spring Boot 관리 버전. 최초 1회 온라인 내려받기(`OFFLINE=0`) 허용 · PR 에 적는다(SEC-020) |
| 5 | `build.gradle` 충돌이 dev · qa 에서 나면 `conflict/` 브랜치에서 푼다 |

## 8. 통합 검증 — V2 는 dev 통합 후에만 확인된다

#4 브랜치에는 Flyway 가 없고 지금의 메모리 DB(`create-drop`)로 동작한다. 따라서 **#4 단독 빌드 · 테스트가 통과해도 `V2__auth.sql` 은 한 번도 실행되지 않은 상태**다.

#4 · #5 가 dev 에 모두 들어간 뒤 아래를 확인하기 전에는 W1 완료로 보지 않는다.

| # | 확인 | 기대 |
|---|---|---|
| 1 | 새 저장소로 기동 | V1 → V2 적용 · `validate` 통과 |
| 2 | V1 만 적용된 저장소(글 있음)로 통합본 기동 | V2 만 추가 적용 · 옛 글 `authorId` null · 조회됨 · 삭제 403 |
| 3 | 로그인 → 글쓰기 → 재시작 → 다시 로그인 | 같은 ID · 내용 · `authorId` |
| 4 | 통합본 전체 테스트 | 통과 |

검수 · 운영에 두 이슈 중 하나만 먼저 가는 경우: #5 만이면 로그인 없이 파일 저장, #4 만이면 로그인 + 메모리 저장(재시작 시 글 사라짐)이다. W1 완료 조건은 둘 다 반영돼야 채워진다.

## 9. 검수 시나리오

| 구분 | 시나리오 | 기대 | 담당 |
|---|---|---|---|
| 정상 | USER · ADMIN 로그인 후 `me` | 사용자 · 역할 식별 | #4 |
| 정상 | 로그인 후 글쓰기 · 목록 | 201 · `author` · `authorId` 가 로그인 사용자 | #4 |
| 정상 | 로그아웃 뒤 `me` | 401 | #4 |
| 정상 | 글 작성 후 같은 저장소로 재시작 | ID · 내용 같음 | #5 |
| 예외 | 틀린 비밀번호 · 없는 아이디 | 같은 401 | #4 |
| 예외 | 비로그인 조회 · 글쓰기 | 거부(401 · CSRF 없으면 403) | #4 |
| 예외 | 남의 글 삭제(ADMIN 포함) | 403 | #4 |
| 예외 | 일반 사용자의 관리자 권한 부여 | 부여 API 없음 · 요청의 `role` 무시 | #4 |
| 예외 | 저장 실패 | 불완전한 글 없음 | #5 |
| 경계 | 본문에 `author` · `authorId` · `role` | 무시 | #4 |
| 경계 | `title` 255 / 256자 · `content` 4000 / 4001자 | 201 / 400 | #4 |
| 경계 | 새 저장소 기동 | 빈 목록 · 첫 글 등록 | #5 |

## 10. 남은 일 (W1 범위 밖 · 별도 이슈 필요)

| # | 내용 |
|---|---|
| 1 | 지침 7장 배포 후 확인 「`GET /api/posts` → 200」은 로그인 필요로 401 이 된다 — 지침 수정 |
| 2 | 약 200명의 BCrypt 해시를 만들고 전달하는 방법 — 생성 도구는 W1 에 없다 |
| 3 | 비밀번호 변경 · 초기화, 계정 삭제 · 차단, 로그인 실패 잠금 — 오픈 전 결정 |
| 4 | 파일 DB 백업 · 보관 위치 |
