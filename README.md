# 게시판 데모 — 사람은 AI하고만 일한다

## 이 레포의 목적

**AX Battery 의 형상관리 · AI 작업 방식을 GitHub 위에서 그대로 시험하는 샘플**이다.

| 구분 | 내용 |
|---|---|
| 구현한다 | 형상관리(브랜치 · 태그 · 릴리스) · GitHub 기능(이슈 · 보드 · 마일스톤 · 위키 · PR · Release) · 스크립트(`scripts/`) · AI 작업 규칙(`AGENTS.md` · `docs/ai-work-guide.md`) |
| 뺀다 | AX 고유 내용만 — 내부망 GitLab 주소 · 배포통제 · Nexus · 업무 도메인 |

내부망 회신 반영 · 시연 준비(sample2) · 지침 변경을 운영까지 반영하는 방식은 `docs/ai-work-guide.md` 11장.

개발만이 아니라 **이슈 · 일정 · 진척 · 형상관리 · 기록**까지 AI에게 맡기는 방식을 보여 주는 시연용 레포다.
코드는 일부러 작다(글 목록 · 쓰기 · 삭제). 기능은 시연 중에 AI가 이슈로 받아 추가한다.

## 구성

| 폴더 | 내용 |
|---|---|
| `backend/` | Spring Boot 3.3 · Java 21 · H2 파일 DB · Flyway · `/api/posts` |
| `frontend/` | React 19 · Vite · `/api` 는 8080으로 프록시 |
| `AGENTS.md` | AI 작업 규칙 (어떤 AI 도구든 같음) |
| `.github/` | 이슈 · PR 템플릿 |
| `scripts/` | 작업 시작 · PR · 브리핑 · 승인 · 릴리스 · 빌드 · 혼입 · 보안 검사 |
| `docs/` | AI 작업 지침 · 보안 개발 지침 (정본) |

## 실행

```bash
cd backend && ./gradlew bootRun          # http://localhost:8080/api/posts
cd frontend && npm install && npm run dev  # http://localhost:5173
```

빌드: `bash scripts/build.sh <브랜치 또는 태그>` → `build/<env>/` (처음 한 번은 `OFFLINE=0`)

## 게시글 저장소

게시글은 H2 파일 DB 에 저장돼 재시작해도 남는다. 스키마는 Flyway(`backend/src/main/resources/db/migration/`)가 만들고, 앱은 시작할 때 모양만 확인한다(`ddl-auto=validate`). 테스트는 메모리 DB 를 쓴다.

| 환경 변수 | 기본값 | 내용 |
|---|---|---|
| `BOARD_DB_URL` | `jdbc:h2:file:./data/board` | DB 위치 |
| `BOARD_DB_USERNAME` | `sa` | DB 계정 |
| `BOARD_DB_PASSWORD` | (빈 값) | DB 비밀번호 |
| `BOARD_USERS_FILE` | (없음) | 계정 일괄 등록 파일 경로. 없으면 계정 없이 기동한다 |
| `BOARD_COOKIE_SECURE` | `false` | HTTPS 로 서비스하면 `true` |

- 기본 위치는 **실행한 폴더** 기준이다(`./gradlew bootRun` 은 `backend/data/`). 산출물 jar 를 다른 폴더에서 실행하면 다른 저장소가 되므로, 같은 글을 보려면 같은 폴더에서 실행하거나 `BOARD_DB_URL` 에 절대 경로를 준다.
- 파일 DB 는 한 번에 한 프로세스만 연다.
- 새 저장소는 글이 없는 상태로 시작한다.

## 로그인 · 계정

- 로그인해야 목록을 보고 글을 쓸 수 있다.
- 가입 화면은 없다. 계정은 운영 담당이 일괄 등록한다.
- 세션은 30분 동안 쓰지 않으면 만료된다. 서버를 재시작하면 다시 로그인한다.

계정 일괄 등록 파일(`BOARD_USERS_FILE`)은 **레포 밖**에 두는 UTF-8 JSON 배열이다. 바꾼 내용은 재기동해야 반영된다.

| 항목 | 내용 |
|---|---|
| `loginId` | 로그인 ID. 4~30자(소문자 · 숫자 · `.` `_` `-`) · 중복 불가 |
| `displayName` | 화면에 보이는 이름. 30자 이하 |
| `role` | `USER` 또는 `ADMIN` |
| `passwordHash` | BCrypt 해시 `$2a` · `$2b` · `$2y` (평문 비밀번호를 쓰지 않는다) |

- 모르는 항목이나 형식 오류가 있으면 기동에 실패한다.
- 기동할 때 `loginId` 기준으로 추가 · 갱신한다. 파일에서 빠진 계정은 삭제하지 않는다.
- 해시 만들기 예: `htpasswd -nBC 10 <loginId>` — 비밀번호는 입력창에 넣고, 출력에서 `:` 뒤가 해시다.

## Windows 에서 실행

스크립트(`scripts/*.sh`)는 **Git Bash 의 `bash`** 로 실행한다. PowerShell · cmd 에서 `bash` 가 WSL 로 잡히면 스크립트가 멈추고 안내한다. 셋 중 하나로 한다.

1. Git Bash 창에서 실행한다.
2. PowerShell · 처음 한 번 — Git 의 bash 를 사용자 PATH 맨 앞에 추가(이미 있으면 그대로). 새 창부터 적용된다.
   ```powershell
   $g = 'C:\Program Files\Git\bin'; $u = [Environment]::GetEnvironmentVariable('Path','User')
   if (($u -split ';') -notcontains $g) { [Environment]::SetEnvironmentVariable('Path', "$g;$u", 'User') }
   ```
   `Linux` 가 나오면 WSL 의 `bash` 가 시스템 PATH(`C:\Windows\System32`)에 있어 사용자 PATH 설정이 앞서지 못하는 PC다. 그때는 1 또는 3.
3. `scripts\sh <스크립트> [인자…]` — 레포의 `scripts/sh.cmd` 가 Git Bash 로 실행한다. 예) `scripts\sh scripts/check-mix.sh issue/3-title-limit 3`

JDK 21 · Node 22 를 설치하지 않은 PC 는 공유 폴더의 `tools.zip` 을 레포 최상위 `tools/` 에 풀어 두면 빌드 스크립트가 먼저 쓴다(`scripts/use-tools.sh` · git 에 올리지 않음).

## 브랜치

`prod`(운영 · `PROD-` 태그) · `qa`(검수 · `QAS-` 태그) · `dev`(개발). 이슈 브랜치 `issue/<번호>-<요약>` 은 `prod` 에서 만들고 같은 브랜치로 dev → qa → prod 에 PR 한다. 규칙은 위키 「정책 가이드」 · `docs/ai-work-guide.md`.
