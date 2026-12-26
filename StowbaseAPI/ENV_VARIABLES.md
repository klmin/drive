# Stowbase 환경변수

`src/main/resources/application.yml` 의 `${...}` 59개를 기준으로 정리했다(필수 17 · 선택 42).
서버(운영·dev·설치본·k8s)는 OS 환경변수로 넣고, 로컬은 `StowbaseAPI/.env` 파일로 넣는다.

| 하려는 일 | 볼 곳 |
|---|---|
| dev·운영·docker·k8s 서버를 처음 띄우기 | 1-1(순서) → 1-2(환경별 값) |
| 서명·암호화 키 3개 만들기 | 1-3(스크립트) · 4번 아래 "서명·암호화 키"(뜻) |
| 기동이 안 될 때 | 1-4 |
| 설치본(StowbaseInstaller) 만들기·설치 | 2번 |
| 로컬에서 띄우기·테스트 | 3번 |
| 키 하나의 뜻·기본값 찾기 | 4번(필수)·5번(선택) |

## 1. 서버 (dev·운영·k8s)

### 1-1. 처음 띄우기 — 순서대로

설정 파일 하나(아래 예: `/etc/stowbase/stowbase.env`)에 값을 모아 두고, 기동할 때마다 그 파일을 읽는다. 프로필(`--spring.profiles.active`)은 필요 없다.

1. **설정 파일 작성** — 4번 필수 값 중 키 3개(`STOWBASE_JWT_SECRET_KEY`·`STOWBASE_SMTP_AES_SECRET_KEY`·`STOWBASE_DOWNLOAD_SECRET_KEY`)를 뺀 14개 + 1-2 의 환경별 값. `$` 가 들어간 값은 작은따옴표로 감싼다.

   ```bash
   export STOWBASE_DATABASE_HOST='db.example.local'
   export STOWBASE_DATABASE_PORT='5432'
   export STOWBASE_DATABASE_NAME='t_stowbase'
   export STOWBASE_DATABASE_USERNAME='t_stowbase_user'
   export STOWBASE_DATABASE_PASSWORD='…'
   export STOWBASE_STORAGE_TYPE='ceph'            # ceph | s3 | rustfs
   export STOWBASE_STORAGE_ENDPOINT='http://…'    # s3 면 대신 STOWBASE_STORAGE_REGION
   export STOWBASE_STORAGE_ACCESS_KEY='…'
   export STOWBASE_STORAGE_SECRET_KEY='…'
   export STOWBASE_STORAGE_BUCKET_NAME='…'
   export GOVERNANCE_SDK_ENDPOINT='http://…/v1'  # 감사 로그를 켤 때만(GOVERNANCE_AUDIT_ENABLED='true') SDK 4개
   export GOVERNANCE_SDK_TENANT_ID='…'
   export GOVERNANCE_SDK_KEY_ID='…'
   export GOVERNANCE_SDK_BASE64_SECRET='…'
   ```

2. **키 3개 추가** — 같은 파일에 키를 만들어 넣는다(1-3). 기존 DB(운영·dev)에 붙는 서버는 `--existing-db` 필수.

   ```bash
   bash StowbaseInstaller/compose/stowbase/generate_secret_keys.sh /etc/stowbase/stowbase.env --existing-db
   ```

   `export STOWBASE_JWT_SECRET_KEY='…'` 등 3줄이 한 곳에 순서대로 쓰이고 권한이 600 이 된다 — `# SecretKey` 주석이 있으면 그 아래, 없고 키 줄(빈 값 `''` 포함)이 있으면 그 자리, 둘 다 없으면 `STOWBASE_DATABASE_PASSWORD` 줄 뒤(없으면 파일 끝)에 `# SecretKey` 와 함께. 흩어진 키 줄은 한 곳으로 모은다. 값이 있는 키는 그대로 두고, 다시 실행해도 파일은 바뀌지 않는다.
3. **기동** — 파일을 읽어(export) 띄운다. 로그는 `/log/stowbase/` 아래(앱 로그 `backend/`, 톰캣 접근 로그 `web/`)에 쌓이므로 그 폴더에 쓰기 권한이 있어야 한다 — 바꾸려면 `LOG_PATH`·`ERROR_LOG_PATH`·`STOWBASE_WEB_LOG_DIRECTORY`(5번).

   ```bash
   source /etc/stowbase/stowbase.env
   java -jar Stowbase-*.jar
   ```

4. **확인** — 로그에 `Started StowbaseApplication`, `curl -s -o /dev/null -w '%{http_code}' localhost:8080/api/v1/common/ping` 이 `200`.

docker·k8s 는 같은 내용을 `KEY=value` 형식(따옴표·`export` 없음)으로 쓴다 — 키는 `generate_secret_keys.sh <파일> --dotenv` 로 추가하고, `docker run --env-file <파일>` 또는 `kubectl create secret generic stowbase-env --from-env-file=<파일>` + Deployment `envFrom: [{secretRef: {name: stowbase-env}}]`. k8s readinessProbe 는 `httpGet /api/v1/common/ping :8080` 을 쓰면 된다. 재기동(컨테이너 재생성·`rollout restart`)해도 같은 파일·Secret 을 쓰는 한 키가 같아 로그인이 유지된다.

### 1-2. 환경별로 더 넣을 값

- **dev**: 키 3개는 로컬 `.env.example` 과 같은 값을 쓴다(같은 dev DB 라 SMTP AES 가 같아야 하고, 그대로 옮기면 가장 간단하다). 기존 dev 동작을 유지하려면 `STOWBASE_FRONT_BASE_URL`(기존 `http://localhost:3000`), `STOWBASE_TENANT_DEV_FALLBACK_ENABLED=true`, 외부 호출 본문 로그 `STOWBASE_REST_CLIENT_TRACE_ENABLED=true`(기존 dev 는 켜짐), 감사 로그 인스턴스 이름 `GOVERNANCE_ORIGIN_INSTANCE_ID`(예: `tfd-dev`). Ceph 용량 조회를 쓰면 `STOWBASE_STORAGE_ADMIN_*` 3개.
- **운영**: 키 3개 — SMTP AES 는 **예전 jar 내장값 그대로**(`--existing-db` 가 넣어 준다), JWT·다운로드는 새로 만든다. `GOVERNANCE_ORIGIN_INSTANCE_ID` 에 설치처 이름, `STOWBASE_EMBED_ALLOWED_ORIGINS` 에 허용 origin 지정(기본 `*`, Stowbase 는 compose 가 stowbase·nginx 에 같은 값을 넘기므로 `env.sh` 가 아니라 compose 환경변수로), HTTPS 로 서비스하면 `STOWBASE_AUTH_COOKIE_SECURE=true`. `STOWBASE_TENANT_DEV_FALLBACK_ENABLED`·`STOWBASE_REST_CLIENT_TRACE_ENABLED` 는 넣지 않는다(기본 `false`).
- **k8s**: 배치 담당이 아닌 파드는 `STOWBASE_SCHEDULER_BATCH_ENABLED=false`.
- **앞단 프록시(Apache·nginx·LB)와 클라이언트 IP**: 앱은 `X-Forwarded-For` 를 직접 읽지 않고, Tomcat 이 **신뢰 프록시에서 온 요청만** 그 헤더로 클라이언트 IP 를 정한다(IP 접근 제한·감사 로그가 이 값을 쓴다). 기본 신뢰 범위는 사설 대역(10/8·172.16/12·192.168/16·127/8 등)이다.
  - Stowbase 번들 nginx 는 `X-Forwarded-For` 를 실제 접속 IP 하나로 **덮어쓰고** 백엔드 포트를 호스트에 열지 않으므로 아래 `SERVER_TOMCAT_REMOTEIP_INTERNALPROXIES` 좁히기가 필요 없다. 앞에 LB 를 더 두면 nginx 의 `set_real_ip_from` 을 설정한다(`template/nginx/README.md`).
  - 프록시가 공인 IP 면(CDN 등) `SERVER_TOMCAT_REMOTEIP_TRUSTEDPROXIES` 에 그 주소 정규식을 넣는다. 안 넣으면 모든 요청이 프록시 IP 로 보인다.
  - 사용자 PC 가 사설 대역에 있는 설치처는 `SERVER_TOMCAT_REMOTEIP_INTERNALPROXIES` 를 **프록시 주소만**으로 좁힌다(예: `10\.0\.1\.5`). 기본 범위 그대로면 사설 대역 사용자가 보낸 `X-Forwarded-For` 도 프록시가 붙인 것으로 보고 따라가, IP 접근 제한을 피할 수 있다.

### 1-3. 키 3개 만들기 — `StowbaseInstaller/compose/stowbase/generate_secret_keys.sh`

키는 **처음 한 번 만들어 파일에 저장하고, 이후 기동마다 같은 값을 쓴다**(기동할 때마다 새로 만들면 로그인 세션이 끊기고 저장된 SMTP 비밀번호를 못 푼다). 키 설명은 4번 아래 "서명·암호화 키".

| 하려는 일 | 실행 | 결과 |
|---|---|---|
| 파일에 만들어 두고 그 파일로 기동(VM) | `bash generate_secret_keys.sh <파일> [--existing-db]` | 파일에 `export KEY='…'` 3줄, 화면에도 출력 |
| docker·k8s 용 파일 | `bash generate_secret_keys.sh <파일> --dotenv [--existing-db]` | 파일에 `KEY=…` 3줄 |
| 만들면서 바로 이 셸에 export | `source generate_secret_keys.sh <파일> [--existing-db]` | 파일 저장 + 현재 셸 export(이어서 `java -jar`) |
| 파일 없이 값만 받아 직접 입력 | `bash generate_secret_keys.sh --print-only [--existing-db] [--dotenv]` | 화면 출력만. **어디에도 저장되지 않으니** 바로 보관(다시 실행하면 다른 값) |
| 설치본 | `setup.sh` 가 자동 실행(2번) | `env.sh` 의 빈 키 3줄을 채움 |

옵션: `--existing-db`(기존 DB — SMTP AES 를 새로 만들지 않고 예전 값), `--dotenv`(`KEY=value` 형식), `--quiet`(값을 화면에 출력하지 않음 — 로그에 남기지 않을 때), `--print-only`(파일 없이 출력만), `-h`(사용법).

- **다시 만들지 않는 기준은 넘긴 파일 안의 값**이다. 키마다 확인해 비어 있는 키만 만든다(`kept (already in file)` 가 나오면 유지). 서버마다 경로를 하나 정해 항상 그 경로로 실행한다 — 다른 경로를 주면 새 키가 만들어진다. 기본 저장 위치는 없다(경로를 안 주면 사용법만 출력).
- 키마다 판정 순서: 파일에 값 있음 → 유지 / 현재 환경변수에 있음 → 그 값을 옮겨 적음(이미 주입된 서버) / SMTP AES + `--existing-db` → 예전 jar 내장값 / 그 밖 → `openssl rand -base64 24` 로 생성.
- 파일의 다른 줄은 건드리지 않는다. 파일·폴더가 없으면 만들고(600·700), 새로 만든 키가 있으면 백업하라는 경고가 나온다.
- **기존 DB(운영·dev)에 붙일 서버는 반드시 `--existing-db`**. 빼먹고 SMTP AES 를 새로 만들면 경고가 나온다 — 파일에서 그 줄을 지우고 `--existing-db` 로 다시 실행.
- `openssl` 이 필요하다(없으면 `dnf -y install openssl`).

### 1-4. 기동이 안 될 때

| 로그에 보이는 것 | 원인 · 조치 |
|---|---|
| `Could not resolve placeholder 'STOWBASE_…'` | 그 필수 값이 주입되지 않음 — 설정 파일을 `source` 했는지, 키 이름 오타 확인 |
| `jwt.secret.key 가 필요합니다 — 환경변수 STOWBASE_JWT_SECRET_KEY 를 주입하세요` | 키 3개가 없음 — 1-3 으로 만들고 다시 `source` |
| `tenantId must not be blank` | 감사 로그를 켰는데 SDK 4개가 비어 있음 — 채우거나 `GOVERNANCE_AUDIT_ENABLED` 를 뺀다 |
| `Access key ID cannot be blank` | 스토리지 access key 가 비어 있음 |
| `The connection attempt failed` · `password authentication failed` | DB 주소·포트 또는 계정·비밀번호 확인(`$` 가 든 비밀번호는 작은따옴표) |
| 기동은 되는데 메일 발송 실패 | SMTP AES 키가 기존 값과 다름 — 기존 DB 면 `--existing-db` 값으로(또는 관리자가 SMTP 비밀번호를 다시 입력) |
| 재기동 후 모두 로그아웃됨 | JWT 키가 바뀜 — 매번 같은 파일을 읽는지 확인 |

## 2. 설치본 체크리스트

설치본의 설정 파일은 `StowbaseInstaller/compose/stowbase/template/stowbase/data/bin/env.sh` 하나다(1-1 의 설정 파일 역할). 이미지 빌드 때 `/root/bin/env.sh` 로 들어가고, 기동 때 `docker-entrypoint.sh`·`stowbase.sh` 가 `source` 한 뒤 `java -jar` 한다. DB·감사 로그 항목은 템플릿에 이미 들어 있고, 스토리지는 `setup.sh`(S3)·`configure_ceph.sh`(Ceph) 가, 키 3개는 `setup.sh` 가 써 넣는다.

- **설치 시 직접 채울 것은 외부 서비스 주소뿐**(Kafka·OpenSearch·ClamAV). 감사 로그를 Governance 로 보내는 설치처만 `GOVERNANCE_AUDIT_ENABLED="true"` 와 `GOVERNANCE_SDK_*` 4개를 채운다.
- **예전 버전에서 올리는 설치처:** 감사 로그와 라이선스 검사의 기본값이 켜짐에서 꺼짐으로 바뀌었다. 계속 쓰려면 올리기 전에 `GOVERNANCE_AUDIT_ENABLED="true"`, `STOWBASE_LICENSE_ENFORCEMENT_ENABLED="true"` 를 직접 넣는다. 넣지 않으면 SDK 값이 있어도 전송이 멈춘다.
- **키 3개는 `setup.sh` 가 자동으로 만든다**(`[[ Secret Keys ]]` 단계에서 `generate_secret_keys.sh` 실행, 값은 로그에 남기지 않음). 템플릿 `env.sh` 의 세 줄은 빈 값이다.

  | 상황 | JWT·다운로드 | SMTP AES |
  |---|---|---|
  | 새 설치(`template/database/postgres/data` 없음·비어 있음) | 새로 생성 | 새로 생성 |
  | 기존 DB 가 있는데 키가 빈 값(새 패키지로 업그레이드) | 새로 생성 | 예전 jar 내장값을 넣음 — 저장된 SMTP 비밀번호를 그대로 푼다 |
  | 이미 값이 있음(재실행·직접 넣음) | 그대로 둠 | 그대로 둠 |

  - 키를 직접 정하고 싶으면 `setup.sh` 실행 전에 `env.sh` 에 넣는다(이후 `setup.sh` 는 손대지 않는다). 키만 다시 확인·보충하려면 `bash generate_secret_keys.sh template/stowbase/data/bin/env.sh`(값이 있으면 유지).
  - `openssl` 이 없으면 이 단계에서 멈춘다 — `dnf -y install openssl` 후 다시 실행.
  - 새로 만든 SMTP AES 키는 그 설치처의 SMTP 비밀번호를 푸는 유일한 키다. `env.sh` 를 백업해 두고, 재설치·이전 때 같은 값을 넣는다.
- 라이선스는 `template/license/license.tfl`(+ 공개키 `thinkfree.public.key`)에 두면 첫 기동 때 등록된다(`STOWBASE_INITIAL_LICENSE_FILE`, docker-compose 가 `/root/weboffice/license` 로 마운트). office 연결은 TFO 에 HTTP Storage 어댑터를 만든 뒤 `STOWBASE_INITIAL_OFFICE_*` 를 채운다 — 주소·서명키(ticket 이면 토큰도)가 다 있어야 저장되고, 둘 다 비워 두면 관리자 화면에서 한다(5번).
- `GOVERNANCE_ORIGIN_INSTANCE_ID="tfd"` 는 설치처 이름으로 바꾸는 것을 권장한다(빈 값 `""` 으로 두면 기본값 대신 빈 이름으로 전송된다).
- 셸 `export` 라 `$` 가 들어간 값(비밀번호 등)은 작은따옴표로 감싼다.

## 3. 로컬 실행 (`.env`)

`StowbaseAPI/.env.example` 을 `StowbaseAPI/.env` 로 복사해 쓴다(값이 다 들어 있음, `.env` 는 git 제외).
`application.yml` 은 `.env` 를 읽지 않는다. 서버가 실수로 로컬 값을 읽지 않도록, `.env` 는 **실행할 때만** 붙인다. 방법은 둘 중 하나를 고른다(기본은 A).

### 3-1. 방법 A — 공유 실행 구성 (기본)

| 실행 | 할 일 |
|---|---|
| IntelliJ | 실행 구성 목록에서 `StowbaseAPI`(리포의 `.run/StowbaseAPI.run.xml`)를 고른다. VM 옵션·작업 디렉터리가 이미 들어 있다 |
| 다른 IDE·터미널 | 작업 디렉터리를 `StowbaseAPI` 로 두고 VM 옵션 `-Dspring.config.import=optional:file:.env[.properties]` 를 넣는다 |
| 프로필 없는 테스트(`AbstractMvcTest` 계열 등) | 따로 할 일 없음 — 테스트 전용 `src/test/resources/config/application.yml` 이 같은 방식으로 `.env` 를 읽는다 |
| test 프로필 테스트(Testcontainers 등) | `.env` 를 읽지 않는다(`application-test.yml` 만) |

- `.env` 는 **properties 형식**(`KEY=VALUE`)이다. 따옴표를 붙이면 따옴표까지 값이 된다 — 특수문자(`@`·`$`·`#`)가 있는 비밀번호도 따옴표 없이 그대로 쓴다.
- 줄 맨 앞의 `#` 만 주석이고, 값 중간의 `#` 은 값으로 읽힌다.
- `STOWBASE_*` 처럼 이 문서의 키는 그 값을 채우고, 점 표기 키(`logging.config` 등)는 그 설정을 직접 덮는다.
- 예전 실행 구성(VM 옵션 없음)으로 띄우면 `${STOWBASE_DATABASE_HOST}` 같은 필수값이 없어 기동이 실패한다(의도) — 실행 구성을 `StowbaseAPI` 로 바꾸면 된다.

### 3-2. 방법 B — IntelliJ Edit Configurations 의 환경변수 파일

`.env` 를 IntelliJ 가 환경변수로 넣어 띄운다(VM 옵션 없음).

1. Run → Edit Configurations → `StowbaseApplication` 실행 구성(Spring Boot 또는 Application)을 연다.
2. Working directory 를 `StowbaseAPI` 모듈 폴더로 둔다(`logging.config` 등 상대 경로 설정 때문).
3. Environment variables 칸 오른쪽의 파일 아이콘으로 `StowbaseAPI/.env` 를 지정한다(칸이 안 보이면 Modify options → Environment variables).
4. VM options 에 `-Dspring.config.import=…` 를 넣지 않는다.
5. `.env` 에서 특수문자(`#`·`$`·공백 등)가 들어간 값을 **작은따옴표**로 감싼다 — `STOWBASE_DATABASE_PASSWORD='…'`. dotenv 관례상 작은따옴표 안은 글자 그대로라 `$` 를 변수로 풀지 않는다(큰따옴표는 `$`·`\` 를 해석할 수 있어 권하지 않음).

주의:

- IntelliJ 는 이 파일을 **dotenv 형식**으로 읽는다. 따옴표가 없으면 값 중간의 `#` 뒤를 주석으로 잘라 버려 DB 비밀번호가 틀어진다(위 5단계가 필요한 이유).
- 반대로 따옴표를 넣은 `.env` 를 **properties 형식으로 읽는 곳**에서는 따옴표까지 값이 되어 DB 접속이 실패한다 — 방법 A 의 공유 실행 구성, 프로필 없는 테스트, 터미널 `./gradlew test`.
  - IntelliJ 에서 프로필 없는 테스트를 돌릴 때는 JUnit 실행 구성(또는 Edit Configurations → Edit configuration templates → JUnit)에도 같은 `.env` 를 환경변수 파일로 지정한다. 환경변수가 `.env` import 보다 우선이라 올바른 값으로 덮인다.
  - 터미널 `./gradlew test` 는 이렇게 덮을 수 없다 — 방법 B 를 쓰는 동안은 IntelliJ 에서 테스트를 돌린다.
- `.env` 를 새로 복사하거나 `.env.example` 에서 값을 옮길 때마다 따옴표를 다시 확인한다(`.env.example` 은 방법 A 기준이라 따옴표가 없다).

### 3-3. 우선순위

실행 인자 > `-D` 시스템 프로퍼티 > OS 환경변수(방법 B·서버 주입) > `.env`(방법 A) > `application.yml` 기본값.
그래서 값 몇 개만 바꿔 띄우고 싶으면, 실행 구성의 Environment variables 칸에 그 키만 적으면 된다(파일이 아니라 칸에 직접 `KEY=VALUE`).

## 4. 필수 — 없으면 기동 실패 (17개)

| 키 | 설명 |
|---|---|
| `STOWBASE_DATABASE_HOST` | PostgreSQL 호스트 |
| `STOWBASE_DATABASE_PORT` | PostgreSQL 포트 |
| `STOWBASE_DATABASE_NAME` | DB 이름 |
| `STOWBASE_DATABASE_USERNAME` | DB 계정 |
| `STOWBASE_DATABASE_PASSWORD` | DB 비밀번호 (설치본 `env.sh`·셸 `export` 에서 `$` 가 있으면 작은따옴표로 감쌀 것. 로컬 `.env` 는 3번 참고) |
| `STOWBASE_STORAGE_ENDPOINT` | 스토리지 주소 — **ceph·rustfs 일 때만** 필수 |
| `STOWBASE_STORAGE_REGION` | 리전 — **s3 일 때만** 필수 |
| `STOWBASE_STORAGE_ACCESS_KEY` | 스토리지 access key |
| `STOWBASE_STORAGE_SECRET_KEY` | 스토리지 secret key |
| `STOWBASE_STORAGE_BUCKET_NAME` | 버킷 이름 |
| `STOWBASE_JWT_SECRET_KEY` | 로그인 토큰 서명 키(HS256). **32글자 이상** — 아래 "서명·암호화 키" |
| `STOWBASE_SMTP_AES_SECRET_KEY` | SMTP 비밀번호를 DB 에 암호화해 저장하는 AES 키. **정확히 16·24·32글자**. **기존 DB 는 원래 값 유지** — 아래 "서명·암호화 키" |
| `STOWBASE_DOWNLOAD_SECRET_KEY` | 다운로드 링크 토큰 서명 키(HMAC-SHA256). 32글자 이상 권장 — 아래 "서명·암호화 키" |
| `GOVERNANCE_SDK_ENDPOINT` | 감사 로그 Governance 서버 주소 (예: `http://host:8081/v1`) |
| `GOVERNANCE_SDK_TENANT_ID` | Governance 테넌트 ID |
| `GOVERNANCE_SDK_KEY_ID` | Governance 키 ID |
| `GOVERNANCE_SDK_BASE64_SECRET` | Governance HMAC 시크릿(base64) |

> - `GOVERNANCE_SDK_*` 4개는 감사 로그를 켰을 때(`GOVERNANCE_AUDIT_ENABLED=true`, 기본 꺼짐)만 필수.

### 서명·암호화 키 (만드는 법은 1-3)

| 키 | 쓰임 | 조건 | 바꾸면 |
|---|---|---|---|
| `STOWBASE_JWT_SECRET_KEY` | 로그인 토큰 HS256 서명 | 32글자 이상 | 로그인 세션이 모두 끊김(다시 로그인) |
| `STOWBASE_SMTP_AES_SECRET_KEY` | 관리자가 입력한 SMTP 비밀번호(구글 앱 비밀번호 등)를 DB 에 AES 로 암호화해 저장 — 구글 값이 아니라 우리가 정하는 값 | 정확히 16·24·32글자 | **DB 에 저장된 SMTP 비밀번호를 못 풀어 메일 발송 실패**(관리자가 SMTP 비밀번호를 다시 입력해야 복구) |
| `STOWBASE_DOWNLOAD_SECRET_KEY` | 다운로드 링크 토큰 HMAC-SHA256 서명, 발송 대기 메일 암호화 | 32글자 이상 권장 | 이미 발급된 다운로드 링크가 무효, 대기 중이던 메일은 실패 |

- 새 값은 세 키 모두 `openssl rand -base64 24`(무작위 24바이트 → 32글자) 하나로 만든다 — 세 조건을 다 만족한다. 키마다 다른 값으로.
- 서버가 스스로 서명·검증(대칭)하므로 외부와 맞출 필요 없다. 같은 DB 를 쓰는 WAS 끼리만 같은 값이면 된다.
- 기존 서버(운영·dev)는 지금까지 jar 내장값으로 돌았다 — SMTP AES 는 그 값을 계속 쓴다(`generate_secret_keys.sh --existing-db` 가 넣는 값, `LEGACY` 상수, 로컬 `.env.example` 과 같은 값).

## 5. 선택 — 안 넣으면 기본값 (79개)

| 키 | 기본값 | 설명 |
|---|---|---|
| `GOVERNANCE_AUDIT_ENABLED` | `false` | 감사 로그를 Governance 로 보낼지. 끄면 우리 DB(`tb_audit_log`)에 저장하고 관리자 화면·내보내기도 DB 를 읽는다. 바꿔도 이미 쌓인 기록은 옮겨지지 않는다 |
| `STOWBASE_AUDIT_LOG_RETENTION` | `365d` | DB 에 저장한 감사 로그의 보관 기간. 지난 기록은 배치가 매일 지운다. 단위를 빼면 일이고 1일보다 짧으면 기동하지 않는다. 개인정보를 5만 명 이상 다루면 접속기록을 2년 이상 보관해야 하므로 `730d` 이상으로 둔다 |
| `GOVERNANCE_ORIGIN_INSTANCE_ID` | `tfd` | 감사 로그에 찍히는 설치 인스턴스 이름(origin.instanceId). **서버마다 설치처 이름을 넣기 권장**(안 넣으면 모든 서버가 `tfd` 로 찍힘). 로컬 `.env` 는 `tfd-local` |
| `STOWBASE_DATABASE_OPTIONS` | (빈 값) | JDBC URL 뒤에 붙일 옵션 (예: `?sslmode=require`) |
| `STOWBASE_DATABASE_PLAN_CACHE_MODE` | `force_generic_plan` | 쿼리 실행 계획 재사용 방식(PostgreSQL `plan_cache_mode`). 특정 쿼리가 느려지거나 DB 메모리가 모자라면(연결마다 계획을 들고 있는다) `auto` 로 되돌린다. 재사용은 드라이버의 준비된 쿼리(`prepareThreshold=1`, yml 고정)에만 적용된다. PgBouncer transaction 모드를 앞에 두면 연결별 `SET` 이 유지되지 않으므로 `ALTER ROLE … SET plan_cache_mode` 로 넣고, PgBouncer 는 `max_prepared_statements` 를 켠다 |
| `STOWBASE_STORAGE_TYPE` | (빈 값 → 코드에서 `ceph`) | `ceph` / `s3` / `rustfs` |
| `STOWBASE_STORAGE_ADMIN_URL` | (빈 값) | Ceph 대시보드 주소 — 스토리지 용량 조회용 |
| `STOWBASE_STORAGE_ADMIN_USERNAME` | (빈 값) | Ceph 대시보드 계정 |
| `STOWBASE_STORAGE_ADMIN_PASSWORD` | (빈 값) | Ceph 대시보드 비밀번호 |
| `STOWBASE_FRONT_BASE_URL` | (빈 값 → 요청 host, 요청이 없는 메일 발송은 등록한 베이스 도메인) | FE 주소. FE·BE 주소가 다를 때 |
| `STOWBASE_SHARE_CONTEXT_PATH` | `/s/` | 공유 링크 경로 |
| `STOWBASE_CORS_ALLOWED_ORIGINS` | (빈 값 → 같은 origin 만) | 쿠키 인증 내부 API 를 부를 수 있는 다른 origin(쉼표 구분) |
| `STOWBASE_EMBED_ALLOWED_ORIGINS` | `*` | Stowbase 를 iframe 으로 넣을 수 있는 origin(쉼표 구분). 운영은 지정 권장 |
| `STOWBASE_AUTH_COOKIE_SECURE` | `false` | 로그인 쿠키 Secure. HTTPS 로 서비스하면 `true` |
| `STOWBASE_AUTH_COOKIE_SAME_SITE` | `Lax` | FE·BE 가 다른 사이트면 `None`(+Secure) |
| `STOWBASE_TENANT_RESOLUTION_MODE` | `SUBDOMAIN` | 테넌트 주소 방식. `SUBDOMAIN` 은 `https://acme.example.com`(와일드카드 DNS·인증서 필요), `PATH` 는 `https://example.com/t/acme`(준비하기 어려운 내부망용). 쓰는 중에 바꾸면 테넌트 주소가 모두 달라져 예전 공유 링크·SSO redirect URI·연동 주소를 새 주소로 고쳐야 한다 |
| `STOWBASE_TENANT_DEV_FALLBACK_ENABLED` | `false` | 테넌트 판별 실패 시 기본 테넌트로 대체. 운영은 반드시 `false` |
| `STOWBASE_SCHEDULER_BATCH_ENABLED` | `true` | 공유 DB 배치 스케줄러(이벤트 발행 포함 — 켠 WAS 가 하나도 없으면 메일·용량 경고·본문 색인(삭제 반영 포함)·민감정보 탐지·악성코드 검사가 멈춘다). k8s 에서 배치 담당이 아닌 파드는 `false` |
| `STOWBASE_REDIS_HOST` | `localhost` | Redis 주소. Redis 는 필수 구성요소다(끄는 스위치 없음) — 캐시 무효화·로그아웃 토큰·요청 수 제한·SSO 세션 토큰 1회 사용에 쓴다. Redis 장애가 서비스 중단이 되지는 않는다(기능마다 DB 조회·메모리 대체·TTL 반영). 상태는 지표 `stowbase_redis_up`, health 에는 넣지 않는다 |
| `STOWBASE_REDIS_PORT` | `6379` | Redis 포트 |
| `STOWBASE_REDIS_PASSWORD` | (빈 값 → 인증 없음) | Redis 비밀번호(`requirepass`). ACL 사용자가 필요하면 `SPRING_DATA_REDIS_USERNAME` |
| `STOWBASE_REDIS_DATABASE` | `0` | Redis DB 번호 |
| `STOWBASE_REDIS_SSL_ENABLED` | `false` | TLS 연결(관리형 Redis 등) |
| `STOWBASE_REDIS_TIMEOUT` | `500ms` | 명령 응답 대기. 짧게 둬야 Redis 가 느릴 때 요청이 붙잡히지 않고 장애 시 동작으로 넘어간다 |
| `STOWBASE_REDIS_CONNECT_TIMEOUT` | `1s` | 연결 대기 |
| `STOWBASE_REDIS_KEY_PREFIX` | `stowbase:` | 모든 키의 접두어. 여러 설치가 Redis 하나를 같이 쓰면 설치마다 다르게. Redis 는 `maxmemory-policy noeviction` 으로 둔다 — 아니면 기동 시 경고(키가 밀려나면 로그아웃 토큰이 통과할 수 있음) |
| `STOWBASE_RATE_LIMIT_ENABLED` | `true` | 로그인 전 화면(로그인·MFA·재설정 링크 요청)·공유 링크 열기·API Key·MCP·전체 검색·zip 다운로드 요청 수 제한. 넘으면 429 + `Retry-After`. WAS 끼리 합산(Redis). Redis 장애 중엔 WAS 마다(실제 한도 = 값 × WAS 대수) |
| `STOWBASE_RATE_LIMIT_LOGIN_PER_ACCOUNT` | `10` | 로그인 — 같은 아이디 분당 횟수(테넌트·화면별). 관리자·슈퍼관리자 화면은 계정 잠금이 없어 이것이 무차별 대입을 막는다 |
| `STOWBASE_RATE_LIMIT_LOGIN_PER_IP` | `100` | 로그인 — 같은 IP 분당 횟수(테넌트별). 회사 NAT 뒤 사용자가 많으면 올린다. IP 는 신뢰 프록시 기준(§1-2) |
| `STOWBASE_RATE_LIMIT_ANONYMOUS_LOGIN_PER_IP` | `30` | 공유 링크 익명 로그인 — 같은 IP 분당 횟수(링크 토큰 추측 방지) |
| `STOWBASE_RATE_LIMIT_MFA_PER_USER` | `5` | MFA 코드 확인(로그인 2단계·첫 설정) — 같은 사용자 분당 횟수. 틀린 MFA 코드는 계정 잠금에 세지 않아 이것이 6자리 코드 추측을 막는다 |
| `STOWBASE_RATE_LIMIT_PASSWORD_RESET_LINK_PER_ACCOUNT` | `3` | 비밀번호 재설정 링크 메일 요청 — 같은 계정 **15분당** 횟수(남의 메일함 폭주 방지) |
| `STOWBASE_RATE_LIMIT_PASSWORD_RESET_LINK_PER_IP` | `20` | 비밀번호 재설정 링크 메일 요청 — 같은 IP 분당 횟수(테넌트별) |
| `STOWBASE_RATE_LIMIT_API_KEY_PER_KEY` | `600` | API Key 하나(MCP OAuth 연동은 사용자·클라이언트 하나) 분당 요청 수 — 순간 600, 평균 초당 10. 외부·내부·`/mcp` 경로가 한 한도를 나눠 쓴다. 대량 동기화 스크립트가 있으면 올린다 |
| `STOWBASE_RATE_LIMIT_SHARE_LINK_ACCESS` | `60` | 공유 링크 열기 — 같은 IP(테넌트별) 분당 횟수, 로그인한 사용자는 사용자 기준. 링크 토큰 추측·대량 조회 방지. 익명 로그인 한도(`ANONYMOUS_LOGIN_PER_IP`)와 따로 센다 |
| `STOWBASE_RATE_LIMIT_SEARCH_PER_USER` | `60` | 전체 검색(목록 `st=ALL`) — 같은 사용자 분당 횟수. 결과를 스크롤해 다음 페이지를 받는 요청도 한 번씩 센다. 익명(공유 링크) 세션은 IP(테넌트별) 기준. 내 드라이브·폴더 목록(`st=MY`)은 세지 않는다 |
| `STOWBASE_RATE_LIMIT_ZIP_DOWNLOAD_PER_USER` | `10` | zip 다운로드 링크 발급(폴더 하나·여러 항목) — 같은 사용자 분당 횟수, 익명 세션은 IP 기준. 발급받은 링크(토큰) 하나는 분당 3번까지만 받을 수 있다(고정). 파일 하나 다운로드는 세지 않는다 |
| `STOWBASE_DOWNLOAD_RESUMABLE_EXPIRE` | `6h` | 파일·버전 다운로드 링크의 수명. 끊긴 다운로드를 같은 링크로 이어받을 수 있는 시간이다. 링크를 쓸 때마다 공유 권한·계정 상태를 다시 확인한다. zip(폴더·여러 항목) 링크는 이어받기가 없어 1분 고정 |
| `STOWBASE_RATE_LIMIT_HEAVY_API_PER_TENANT` | `3000` | 테넌트 하나의 전체 검색 + zip 다운로드 링크 발급 합계 분당 — 한 테넌트가 서버를 독점하지 못하게. 사용자가 많은 테넌트에서 정상 사용이 걸리면(`stowbase_rate_limit_rejected_total{rule="heavy-tenant"}`) 올린다 |
| `STOWBASE_REST_CLIENT_TRACE_ENABLED` | `false` | 외부 호출 요청·응답 본문까지 로그(본문 버퍼링). 운영은 `false`, dev·로컬은 `true` |
| `STOWBASE_SUPER_ADMIN_ALLOWED_IPS` | (빈 값 → 제한 없음) | 슈퍼어드민 접근 허용 IP·CIDR(쉼표 구분) |
| `STOWBASE_SUPER_ADMIN_EXTERNAL_API_KEY` | (빈 값) | 슈퍼어드민 외부 API 고정 키 |
| `STOWBASE_TIME_ZONE` | `Asia/Seoul` | 날짜 해석·표시 시간대 |
| `STOWBASE_TOMCAT_CONNECTION_TIMEOUT` | `20s` | 톰캣이 요청 줄·본문 읽기 한 번을 기다리는 상한. 바이트를 멈춘 업로드 연결은 이 시간 뒤 끊기고 업로드 허가를 반납. 읽기 한 번 기준이라 조금씩 흘려 보내는 연결은 Apache 면 `mod_reqtimeout`(최소 속도)이 막는다. Stowbase nginx 의 `client_body_timeout`(60초)은 읽기 사이 간격만 보고 최소 속도는 없다 |
| `STOWBASE_WEB_LOG_ENABLED` | `true` | 톰캣 액세스 로그 |
| `STOWBASE_WEB_LOG_DIRECTORY` | `/log/stowbase/web` | 액세스 로그 폴더 |
| `STOWBASE_WEB_LOG_PATTERN` | `[%{yyyy-MM-dd HH:mm:ss}t] \| [%I] \| %h \| "%r" \| %s \| %b \| ...` | 액세스 로그 형식. URL 의 토큰·티켓·키 값은 형식과 상관없이 `***` 로 가린다 |
| `STOWBASE_WEB_LOG_MAX_DAYS` | `14` | 액세스 로그 보관 일수 |
| `STOWBASE_FILE_CONTENT_READ_MAX_SIZE` | `10MB` | MCP 파일 읽기 상한 |
| `STOWBASE_FILE_CONTENT_READ_MAX_CHARS` | `50000` | MCP 파일 읽기 글자 상한 |
| `STOWBASE_FILE_CONTENT_DOWNLOAD_MAX_SIZE` | `10MB` | MCP 다운로드 상한 |
| `STOWBASE_FILE_CONTENT_WRITE_MAX_SIZE` | `512KB` | MCP 업로드 상한 |
| `STOWBASE_FILE_CONTENT_CHARSET_CONFIDENCE_THRESHOLD` | `80` | 평문 인코딩 감지 신뢰도 문턱 |
| `STOWBASE_SSO_CALLBACK_PATH` | `/sso/callback` | SSO 콜백 경로 |
| `STOWBASE_BRANDING_TAB_TITLE` | `Stowbase` | 브라우저 탭 제목 기본값 |
| `STOWBASE_BRANDING_SERVICE_NAME` | `Stowbase` | 서비스 이름 기본값 |
| `STOWBASE_MFA_TOTP_ISSUER` | `Stowbase` | OTP 앱에 표시되는 발급자 |
| `TFO_TICKET_OPEN_TTL` | `60s` | 오피스 문서 열기 티켓 유효 시간 |
| `TFO_STORAGE_SESSION_TTL` | `24h` | 오피스 저장 세션 유효 시간 |
| `STOWBASE_FLYWAY_ENABLED` | `true` | 기동 시 Flyway 로 테이블·기초 데이터 마이그레이션(빈 DB 면 V1 실행, 이력 있는 DB 면 남은 V 만 실행). DB·계정은 미리 만들어 둬야 한다 |
| `STOWBASE_FLYWAY_BASELINE_ON_MIGRATE` | `false` | 테이블은 있는데 Flyway 이력이 없는 DB(예전 `initialize.sql` 로 만든 DB)를 만났을 때: `false` = 기동 실패, `true` = V1 을 실행하지 않고 "V1 적용됨"(baseline)만 기록한 뒤 V2 부터 적용. 스키마가 V1 과 같은지는 검사하지 않는다. 로컬 `.env.example` 은 `true`(공용 dev DB), 설치기·서버는 `false`(예전 설치 업그레이드 첫 기동만 `true`) |
| `STOWBASE_INITIAL_LICENSE_FILE` | (빈 값 → 건너뜀) | 첫 기동 때 등록할 라이선스 파일 경로(설치기 `/root/weboffice/license/license.tfl`). 대상 테넌트(활성 자체관리 테넌트가 하나뿐일 때 그 테넌트, 첫 설치면 1 — 0개·여러 개면 라이선스·office 둘 다 건너뜀)에 라이선스가 없을 때만 업로드와 같은 검증으로 등록. 파일이 없거나 실패하면 건너뛰고 관리자 화면에서 업로드 |
| `STOWBASE_LICENSE_ENFORCEMENT_ENABLED` | `false` | 라이선스 검사. `true` 면 등록·유효한 라이선스가 없을 때 사용자 로그인을 막고(프론트), 시트 수 제한·워터마크·관리자 배너·온라인 인증이 동작하며, 화이트라벨은 유료 라이선스만 쓴다. `false` 면 막거나 표시하는 것이 없고 화이트라벨은 누구나 쓴다. 등록된 라이선스는 지우지 않는다 |
| `STOWBASE_INITIAL_OFFICE_DOMAIN` | (빈 값 → 건너뜀) | 첫 기동 때 저장할 office(TFO) 주소(http/https). **이 값이 있어야 office 초기 설정을 시도한다.** 대상 테넌트에 office 설정이 없을 때만(주소가 비어 있고, 연결 방식을 저장한 적 없고, 서비스 관리 테넌트가 아닐 때) 관리자 화면 저장과 같은 검증을 통과하면 아래 값과 함께 통째로 저장. 하나라도 검증에 걸리면 아무것도 저장하지 않고 경고 로그 — 관리자 화면에서 설정 |
| `STOWBASE_INITIAL_OFFICE_ADAPTER_NAME` | (빈 값 → 테넌트 번호) | TFO HTTP Storage 어댑터 이름(영숫자·`_`·`-`, 128자 이내). 비우면 관리자 화면과 같이 테넌트 번호(예: `1`)로 저장 — TFO 에 만든 이름과 다르면 화면에서 고친다 |
| `STOWBASE_INITIAL_OFFICE_AUTH_MODE` | `ticket` | office 인증 방식 `ticket` \| `legacy`(관리자 화면 기본값과 같음). 빈 값 `""` 으로 선언하면 기본값이 적용되지 않아 검증에 걸린다 |
| `STOWBASE_INITIAL_OFFICE_CONNECTION_TYPE` | `onPremise` | office 연결 방식 `onPremise` \| `none` — 값은 그대로 넘기고 허용값 검증·저장 규칙은 관리자 화면 저장과 같다. `none` 이면 연결 방식만 저장되고(주소·토큰·서명키는 저장 안 됨) 이후 기동에서는 이미 설정된 것으로 보고 건너뛴다. 빈 값 `""` 으로 선언하면 검증에 걸린다 |
| `STOWBASE_INITIAL_OFFICE_TICKET_SERVICE_TOKEN` | (빈 값) | 티켓 발급용 서비스 토큰 — 인증 방식이 `ticket` 이면 필수 |
| `STOWBASE_INITIAL_OFFICE_HTTP_STORAGE_REQUEST_JWT_SECRET` | (빈 값) | HTTP Storage 요청 서명 키 — 필수, UTF-8 32바이트 이상 |

> 로그 파일 경로는 `log/log4j2-server.yml` 에서 읽는다: `LOG_PATH`(기본 `/log/stowbase/backend/stowbase-server`), `ERROR_LOG_PATH`(기본 `/log/stowbase/backend/error/stowbase-error`).

### 5-1. 문서 AI (요약·Q&A·본문 검색 — `docs/design/document-ai.md`)

Kafka·OpenSearch 는 필수 구성요소다(끄는 스위치 없음). 본문 추출·키워드 검색·민감정보 탐지는 항상 준비돼 있고, 요약·의미 검색·Q&A 는 `STOWBASE_DOCUMENT_AI_PROVIDER` 를 넣은 서버에만 있다. 둘이 죽어도 업로드·내려받기는 계속된다 — Kafka 가 없으면 이벤트가 DB(`tb_outbox_event`)에 쌓였다가 이어서 처리되고, OpenSearch 가 없으면 이름 검색만 된다.

- 토픽은 앱이 만든다. Kafka 를 앱보다 늦게 띄워도 1분마다 다시 시도한다. Kafka 가 없는 동안에는 기동이 몇 초 늦어지고 미발행 행이 계속 쌓이므로 지표 `stowbase.outbox.unpublished` 로 적체를 본다.
- 운영 브로커는 `auto.create.topics.enable=false` 로 둔다. 켜져 있으면 앱이 만들기 전에 브로커 기본값으로 토픽이 생겨 복제 수가 `STOWBASE_DOCUMENT_TOPIC_REPLICAS` 와 달라질 수 있고, 복제 수는 나중에 앱이 고치지 못한다.
- OpenSearch 가 약 30초 넘게 죽어 있으면 그동안의 색인 이벤트는 `.dlq` 토픽으로 빠진다. 복구한 뒤 DLQ 보관 기간(기본 3일) 안에 원래 토픽으로 다시 넣는다. 워커가 DB 의 현재 상태로 처리하므로 여러 번 넣어도 된다. 그동안에도 검색 결과는 DB 권한과 상태로 다시 거르므로 막힌 파일이나 지운 파일은 나오지 않는다.

  ```bash
  for t in stowbase.document.extracted stowbase.resource.metadata; do
    kafka-console-consumer.sh --bootstrap-server "$BROKER" --topic "$t.dlq" --from-beginning --timeout-ms 10000 \
        --property print.key=true --property key.separator='|' \
      | kafka-console-producer.sh --bootstrap-server "$BROKER" --topic "$t" \
        --property parse.key=true --property key.separator='|'
  done
  ```

  보관 기간이 지났으면 관리자 화면의 '기존 파일 색인'을 돌린다. 아직 색인되지 않은 파일만 처리하므로, 장애 중에 복원·이동·영구 삭제한 파일은 고쳐지지 않는다.

이미지·스캔 PDF 의 글자는 tesseract 로 읽는다(`docs/design/ocr.md`). 설치본 이미지(`template/stowbase/Dockerfile`)에는 들어 있다. jar 를 직접 띄우는 서버에는 아래를 깔고 다시 띄운다. 없으면 기동 로그에 `[Ocr] … not found` 경고가 남고 이미지·스캔본은 본문 검색이 되지 않는다. 워커(`STOWBASE_DOCUMENT_WORKER_ENABLED`)가 켜진 WAS 는 모두 같게 깔아야 한다 — 엔진이 없는 WAS 가 추출을 맡은 이미지·스캔본은 읽지 못한 것으로 끝나 백필을 돌려야 읽힌다.

```bash
dnf -y install tesseract tesseract-langpack-kor tesseract-langpack-eng   # Rocky·RHEL 9 (기본 저장소, EPEL 불필요)
apt-get install -y tesseract-ocr tesseract-ocr-kor                       # Ubuntu·Debian (영어 포함)
brew install tesseract tesseract-lang                                    # macOS(개발용)
tesseract --list-langs                                                   # eng, kor 가 보여야 한다
```

켜기 전에 올린 파일은 관리자 화면의 '기존 파일 색인'으로 읽는다.

제공자를 나중에 넣으면 관리자 화면의 '기존 파일 색인'을 한 번 돌린다 — 이미 색인된 파일도 벡터까지 다시 색인된다(본문이 그 서비스로 전송된다). 테넌트별 사용 여부는 관리자 API(`PUT /api/v1/admins/document-ai`)로 켠다(기본 off).
로컬은 `docker compose -f docker-compose.local.yml up -d` 가 함께 띄운다(Dashboards 는 `--profile dashboards`).

**로컬 LLM(Ollama)** — 외부 API 없이 요약·Q&A·AI 어시스턴트를 개발 PC 에서 볼 때 쓴다. OpenAI 와 같은 형식의 API 라 접속 주소와 모델만 바꾼다.

```bash
docker compose -f docker-compose.local.yml --profile ollama up -d ollama
docker compose -f docker-compose.local.yml exec ollama ollama pull qwen3.5:9b   # 약 6.6GB. 메모리가 모자라면 qwen3.5:4b(약 3.3GB)
docker compose -f docker-compose.local.yml exec ollama ollama pull bge-m3       # 임베딩, 약 1.2GB
```

1. `.env` 에서 `.env.example` 의 '로컬 LLM' 블록을 풀고, `STOWBASE_SCHEDULER_BATCH_ENABLED=true` 로 둔다(꺼져 있으면 색인이 돌지 않는다).
2. 앱을 띄우고 관리자 화면에서 문서 AI 를 켠 뒤, 이미 있는 파일은 '기존 파일 색인'을 한 번 돌린다. 임베딩 모델을 바꿀 때(OpenAI 로 돌아갈 때도)마다 다시 돌린다.

- 답변 모델만 바꾸고 임베딩을 OpenAI 로 두면 문서 내용이 여전히 밖으로 나간다. 둘 다 바꾼다.
- 추론 강도는 `none` 으로 둔다. Qwen 3.5 는 비워 두면 답하기 전에 길게 추론해 매우 느리고 출력 상한을 다 쓴다.
- 입력이 `OLLAMA_CONTEXT_LENGTH`(8192)를 넘으면 앞부분이 알림 없이 잘린다. 요약은 `STOWBASE_DOCUMENT_SUMMARY_MAX_INPUT_TOKENS=5000` 으로 나눠 넣지만, 수십 쪽 문서의 부분 요약을 합칠 때나 긴 답변이 여러 번 쌓인 대화에서는 넘을 수 있다. 메모리가 되면 `OLLAMA_CONTEXT_LENGTH` 를 늘린다.
- GPU 가 없으면 질문 하나에 수십 초가 걸린다. NVIDIA GPU 를 쓰려면 NVIDIA Container Toolkit 을 깔고 ollama 서비스에 `gpus: all` 을 더한다. macOS 의 도커는 GPU 를 쓰지 못하므로 [Ollama 앱](https://ollama.com/download)을 직접 깔아 같은 포트로 띄우고, 입력 길이(`OLLAMA_CONTEXT_LENGTH=8192`)도 맞춘다.
- 유사도 하한(`*_MIN_SIMILARITY`)은 OpenAI 임베딩으로 잰 값이라 관련 없는 문서가 근거·유사 문서에 더 섞일 수 있다. 답변 품질은 운영에서 쓸 모델로 확인한다.

| 키 | 기본값 | 설명 |
|---|---|---|
| `STOWBASE_DOCUMENT_AI_PROVIDER` | `none` | `openai`(LLM·임베딩 — `OPENAI_API_KEY` 필요) \| `hash`(외부 호출 없는 로컬 해시 임베딩 — 개발·부하 측정용, 의미 검색 품질 없음) \| `none`. `none` 이면 요약·의미 검색·Q&A 가 없다(API 는 503) |
| `OPENAI_API_KEY` | (빈 값) | OpenAI 키. **환경변수로만 넣고 파일·저장소에 커밋하지 않는다** |
| `STOWBASE_DOCUMENT_CHAT_MODEL` | `gpt-4.1-mini` | 요약·Q&A 모델 |
| `STOWBASE_DOCUMENT_CHAT_REASONING_EFFORT` | (비움) | 추론 강도. gpt-4.x 는 비워 둔다(받지 않음). gpt-5.x 는 `none` 권장 — 추론 모델(gpt-5.5 등)은 비워 두면 temperature 를 거부해 호출이 실패하고, 추론을 켜면 추론 토큰이 출력 상한을 먹어 응답이 잘릴 수 있다 |
| `STOWBASE_ASSISTANT_ROUTER_MODEL` | (비움) | AI 어시스턴트 라우터 모델 — 비우면 `STOWBASE_DOCUMENT_CHAT_MODEL` 과 그 추론 강도 |
| `STOWBASE_ASSISTANT_ROUTER_REASONING_EFFORT` | (비움) | 라우터 모델을 정했을 때 그 모델의 추론 강도(위와 같은 규칙). Q&A 설정을 물려받지 않는다 |
| `STOWBASE_DOCUMENT_EMBEDDING_MODEL` | `text-embedding-3-small` | 임베딩 모델 |
| `STOWBASE_DOCUMENT_EMBEDDING_DIMENSIONS` | `1536` | 임베딩 차원 — 바꾸면 새 인덱스로 재색인 |
| `STOWBASE_DOCUMENT_EMBEDDING_BATCH_SIZE` | `64` | 임베딩 호출당 청크 수 — 429 가 나면 낮춘다 |
| `STOWBASE_DOCUMENT_SUMMARY_MAX_INPUT_TOKENS` | `100000` | 요약 1회 LLM 입력 상한 — 넘는 문서는 나눠 요약한 뒤 합친다(map-reduce) |
| `STOWBASE_DOCUMENT_SUMMARY_MAX_OUTPUT_TOKENS` | `1000` | 요약 출력 토큰 상한 |
| `STOWBASE_DOCUMENT_QA_CANDIDATES` | `30` | 질의응답: 키워드(BM25)·벡터(kNN) 검색별 후보 청크 수 |
| `STOWBASE_DOCUMENT_QA_EVIDENCES` | `6` | 질의응답: 권한 재확인 뒤 LLM 에 넣는 근거 청크 수 |
| `STOWBASE_DOCUMENT_QA_MAX_CHUNKS_PER_FILE` | `4` | 질의응답: 근거 중 한 파일에서 쓰는 청크 수 상한(큰 파일 하나가 근거를 독점하지 않게) |
| `STOWBASE_DOCUMENT_QA_MIN_TERM_MATCH_PERCENT` | `60` | 질의응답: 키워드 검색 후보가 포함해야 하는 질문 낱말 비율(%). 낱말이 2개 이하면 모두. 흔한 낱말 하나만 겹친 문서를 거른다 |
| `STOWBASE_DOCUMENT_QA_MIN_SIMILARITY` | `0.2` | 질의응답: 벡터 검색 후보의 코사인 유사도 하한. 이 아래만 있으면 근거 없음으로 LLM 을 부르지 않는다. 0.2 는 text-embedding-3-small 실측값 — 임베딩 모델을 바꾸면 다시 잰다 |
| `STOWBASE_DOCUMENT_QA_MAX_QUESTION_LENGTH` | `1000` | 질문 글자 수 상한 |
| `STOWBASE_DOCUMENT_QA_MAX_OUTPUT_TOKENS` | `1000` | 답변 출력 토큰 상한 |
| `STOWBASE_DOCUMENT_SIMILAR_SIZE` | `5` | 유사 문서: 보여 주는 파일 수 |
| `STOWBASE_DOCUMENT_SIMILAR_CANDIDATES` | `20` | 유사 문서: 권한 재확인 전에 가져오는 후보 수 |
| `STOWBASE_DOCUMENT_SIMILAR_MIN_SIMILARITY` | `0.45` | 유사 문서: 이보다 덜 비슷한(코사인) 파일은 보이지 않는다. 0.45 는 text-embedding-3-small 실측값 — 임베딩 모델을 바꾸면 다시 잰다 |
| `STOWBASE_DOCUMENT_LABEL_MAX_OUTPUT_TOKENS` | `1000` | 자동 분류·태그: 출력 토큰 상한. 추론 토큰도 여기 든다 — 추론을 켠 뒤 로그에 `label response hit the output limit` 이 보이면 올린다 |
| `STOWBASE_DOCUMENT_LABEL_CONCURRENCY` | `1` | 자동 분류·태그: 컨슈머 수(WAS 당). 올리면 백필이 빨라지지만 요약·Q&A 와 LLM 요청 한도를 나눠 쓴다 |
| `STOWBASE_DOCUMENT_SEARCH_ENABLED` | `true` | 전체 검색에 본문 매치·하이라이트를 더한다(테넌트 opt-in 도 켜져 있어야). 끄면 기존 이름 검색 |
| `STOWBASE_DOCUMENT_SEARCH_MAX_FILES` | `200` | 본문 매치로 더하는 파일 수 상한(점수 순) |
| `STOWBASE_DOCUMENT_WORKER_ENABLED` | `true` | 이 WAS 에서 Kafka 워커(추출·색인·메타)를 돌릴지. API 전용 WAS 는 `false` |
| `STOWBASE_DOCUMENT_EXTRACT_CONCURRENCY` | `2` | 추출 컨슈머 수(WAS 당) |
| `STOWBASE_DOCUMENT_INDEX_CONCURRENCY` | `4` | 색인(임베딩) 컨슈머 수 |
| `STOWBASE_DOCUMENT_METADATA_CONCURRENCY` | `2` | 메타 반영 컨슈머 수 |
| `STOWBASE_DOCUMENT_EXTRACT_MAX_FILE_SIZE` | `50MB` | 넘으면 추출하지 않고 `TOO_LARGE` |
| `STOWBASE_DOCUMENT_EXTRACT_WRITE_LIMIT` | `2000000` | 추출 글자 수 상한 — 넘으면 잘라서 저장(`truncated`) |
| `STOWBASE_DOCUMENT_EXTRACT_TIMEOUT` | `60s` | 파일당 추출 시간 상한 |
| `STOWBASE_DOCUMENT_COMPARE_CONCURRENCY` | `2` | 버전 비교를 동시에 하는 수(WAS 당). 요청마다 두 버전의 본문을 새로 뽑는다. 크기·글자 수·시간 상한은 추출 설정과 같다 |
| `STOWBASE_DOCUMENT_OCR_ENABLED` | `true` | 이미지·스캔 PDF 의 글자를 tesseract 로 읽어 검색·요약·민감정보 검사에 쓴다. 서버에 명령이나 언어 팩이 없으면 경고만 남기고 쓰지 않는다(설치본 이미지에는 들어 있다). 켜기 전에 올린 파일은 백필로 읽는다: 문서 AI 를 켠 테넌트는 "기존 파일 색인", 민감정보 탐지만 켠 테넌트는 "기존 파일 검사". 끄면 기다리던 파일도 읽지 않고 끝낸다 |
| `STOWBASE_DOCUMENT_OCR_LANGUAGES` | `kor+eng` | 읽을 언어. 늘리면 언어 팩(`tesseract-langpack-*`)도 깔아야 하고 그만큼 느려진다 |
| `STOWBASE_DOCUMENT_OCR_MAX_PAGES` | `30` | 파일당 읽는 쪽 수 — 넘으면 앞부분만(`truncated`) |
| `STOWBASE_DOCUMENT_OCR_TIMEOUT` | `5m` | 파일당 시간 상한 — 넘으면 그때까지 읽은 것만 |
| `STOWBASE_DOCUMENT_OCR_CONCURRENCY` | `1` | 동시에 읽는 파일 수(WAS 당) — 파일 하나가 CPU 하나를 계속 쓴다. 테넌트·사용자마다 돌아가며 읽는다. 늘리면 WAS 메모리도 그만큼 더 둔다(`StowbaseInstaller/kubernetes/README.md`) |
| `STOWBASE_DOCUMENT_TOPIC_PARTITIONS` | `6` | 토픽 파티션 수(없을 때 만들면서) — 워커 동시성 합보다 크게 |
| `STOWBASE_DOCUMENT_TOPIC_REPLICAS` | `1` | 토픽 복제 수 |
| `STOWBASE_DOCUMENT_DLQ_RETENTION` | `3d` | DLQ 보관 기간 — 복구는 백필로 하므로 원인 확인용 |
| `STOWBASE_DOCUMENT_DLQ_RETENTION_BYTES` | `256MB` | DLQ 파티션당 용량 상한 |
| `STOWBASE_KAFKA_BOOTSTRAP_SERVERS` | `localhost:9092` | Kafka 주소 |
| `STOWBASE_KAFKA_MAX_POLL_RECORDS` | `20` | 한 번에 가져오는 레코드 수 |
| `STOWBASE_KAFKA_MAX_POLL_INTERVAL_MS` | `1800000` | poll 간격 상한(추출·임베딩이 길어서 30분) |
| `STOWBASE_OPENSEARCH_URL` | `http://localhost:9200` | OpenSearch 주소 |
| `STOWBASE_OPENSEARCH_USERNAME` | (빈 값) | 기본 인증 계정(보안 플러그인 사용 시) |
| `STOWBASE_OPENSEARCH_PASSWORD` | (빈 값) | 기본 인증 비밀번호 |
| `STOWBASE_OPENSEARCH_REPLICAS` | `0` | 인덱스 복제 수(만들 때) |

### 5-2. 악성코드 검사 (ClamAV — `docs/design/malware-scan.md`)

clamd 는 필수 구성요소다(끄는 스위치 없음, 메모리 최대 약 2GB). 테넌트는 기본 켜짐이고 관리자 화면에서 끌 수 있다. clamd 가 죽으면 검사만 실패(`FAILED`)로 남고 업로드·내려받기는 계속된다('검사 전 차단'을 켠 테넌트는 막힌다). 내용 변경 토픽과 파티션 설정(`STOWBASE_DOCUMENT_TOPIC_*`)을 문서 AI 와 함께 쓴다.
로컬은 `docker compose -f docker-compose.local.yml up -d` 가 함께 띄운다.

> **`STOWBASE_MALWARE_ENABLED=false`(기본값)로 쓰던 서버를 올릴 때**: 그동안 올린 파일에는 검사 결과가 없다. '검사 전 차단'을 켠 테넌트가 있으면 이 파일들이 바로 막히므로, clamd 를 먼저 준비하고 그 테넌트의 '검사 전 차단'을 끈 상태로 올린 뒤 '기존 파일 검사'가 끝나면 다시 켠다. 옛 버전 화면은 이 설정이 잠겨 있으므로 서버를 내린 상태에서 SQL 로 끈다(`UPDATE tb_system_config SET value_text = 'false' WHERE setting_key = 'malware_block_unscanned'`, 대상 테넌트를 먼저 적어 둔다). 확인: `SELECT tenant_seq FROM tb_system_config WHERE setting_key = 'malware_block_unscanned' AND value_text = 'true'`

| 키 | 기본값 | 설명 |
|---|---|---|
| `STOWBASE_CLAMD_HOST` | `localhost` | clamd 주소 |
| `STOWBASE_CLAMD_PORT` | `3310` | clamd 포트 |
| `STOWBASE_CLAMD_CONNECT_TIMEOUT` | `3s` | clamd 연결 시간 상한 |
| `STOWBASE_CLAMD_READ_TIMEOUT` | `120s` | 파일 하나 검사 응답 시간 상한 |
| `STOWBASE_MALWARE_MAX_FILE_SIZE` | `100MB` | 넘으면 검사하지 않고 `SKIPPED`(`TOO_LARGE`). clamd 의 `StreamMaxLength`·`MaxFileSize` 와 같거나 작게 — 넘으면 clamd 가 검사 없이 OK 를 줄 수 있다 |
| `STOWBASE_MALWARE_WORKER_ENABLED` | `true` | 이 WAS 에서 검사 워커를 돌릴지. API 전용 WAS 는 `false` |
| `STOWBASE_MALWARE_CONCURRENCY` | `2` | 검사 컨슈머 수(WAS 당) — clamd 스레드 수(`MaxThreads`, 기본 10)를 넘지 않게 |
| `STOWBASE_MALWARE_RETRY_ATTEMPTS` | `5` | clamd 장애 시 재시도 횟수 — 다 실패하면 `stowbase.malware.scan.dlq` 로 보내고 상태는 `FAILED` |

### 5-3. 메일·용량 경고 (`docs/design/mail-queue.md`)

메일과 업로드 뒤 용량 경고는 Kafka 를 거친다. 메일 내용(초기 비밀번호·재설정 토큰 포함)은 `STOWBASE_DOWNLOAD_SECRET_KEY` 에서 뽑은 키로 암호화해 `tb_mail` 에만 두고, 보내거나 포기하면 지운다. 이 키를 바꾸면 대기 중이던 메일은 실패로 끝난다.

| 키 | 기본값 | 설명 |
|---|---|---|
| `STOWBASE_NOTIFICATION_WORKER_ENABLED` | `true` | 이 WAS 에서 메일·용량 경고 워커를 돌릴지. **모든 WAS 가 `false` 면 메일이 나가지 않는다** |
| `STOWBASE_NOTIFICATION_CONCURRENCY` | `3` | 토픽마다 이벤트 동시 처리 수(WAS 당). 메일 동시 발송 수는 `STOWBASE_MAIL_LANE_CONCURRENCY` |
| `STOWBASE_NOTIFICATION_TOPIC_PARTITIONS` | `6` | 토픽 파티션 수(없을 때 만들면서) |
| `STOWBASE_NOTIFICATION_TOPIC_REPLICAS` | `STOWBASE_DOCUMENT_TOPIC_REPLICAS` 와 같음 | 토픽 복제 수 |
| `STOWBASE_MAIL_EXPIRY` | `24h` | 이 시간 안에 못 보내면 포기한다. 재설정 메일은 링크 유효 시간(1시간)까지 |
| `STOWBASE_MAIL_MAX_ATTEMPTS` | `10` | 발송 시도 상한 — 기본값이면 첫 실패부터 약 9~13시간에 걸쳐 시도 |
| `STOWBASE_MAIL_RETRY_INTERVAL` | `1m` | 첫 재시도 간격. 실패할 때마다 두 배(+최대 50% 흩뜨림) |
| `STOWBASE_MAIL_SEND_TIMEOUT` | `3m` | 한 건을 보내는 데 쓰는 전체 시간 상한. 응답 한 번은 2분까지 기다린다(고정) |
| `STOWBASE_MAIL_LANE_CONCURRENCY` | `2` | 테넌트·메일 종류마다 동시에 보내는 수(WAS 당). 한 통마다 SMTP 에 새로 접속하므로, 접속 횟수를 제한하는 메일 서버면 `1` |
| `STOWBASE_MAIL_RETENTION` | `30d` | 끝난 발송 기록 보관 기간 |

### 5-4. 썸네일 (`docs/design/thumbnail.md`)

이미지와 PDF 첫 쪽의 썸네일을 Kafka 워커가 만든다. 내용 변경 토픽과 파티션 설정(`STOWBASE_DOCUMENT_TOPIC_*`)을 문서 AI 와 함께 쓴다.

| 키 | 기본값 | 설명 |
|---|---|---|
| `STOWBASE_THUMBNAIL_WORKER_ENABLED` | `true` | 이 WAS 에서 썸네일 워커를 돌릴지. API 전용 WAS 는 `false` |
| `STOWBASE_THUMBNAIL_CONCURRENCY` | `1` | 토픽마다 동시에 만드는 수(WAS 당) — 하나마다 프로세스를 띄운다. 보통 300MB 안쪽이고 악성 파일이면 힙 상한 + 1.25GB 까지 쓴다. 토픽이 둘이라 기본값이면 최대 두 개 |
| `STOWBASE_THUMBNAIL_MAX_FILE_SIZE` | `50MB` | 이보다 큰 원본은 만들지 않는다 |
| `STOWBASE_THUMBNAIL_MAX_PIXELS` | `50000000` | 이보다 픽셀이 많은 이미지는 만들지 않는다(메모리 보호) |
| `STOWBASE_THUMBNAIL_MAX_HEAP` | `512MB` | 파일마다 따로 띄우는 프로세스의 힙 상한 — WAS 힙과 별도다. 넘으면 그 파일만 만들지 못한다 |
