#!/usr/bin/env bash
# E2E 스택 — 실제 백엔드(jar)·PostgreSQL·RustFS·Redis·Kafka 앞에 설치본 nginx 설정으로 화면 빌드 결과를 띄운다.
# 로컬 개발 DB(stowbase)·버킷은 건드리지 않고 stowbase_e2e DB·stowbase-e2e 버킷·전용 Redis·Kafka 를 따로 쓴다. Docker·Java 25 필요
# (PATH 의 java 가 25 가 아니면 E2E_JAVA=<java 실행 파일>).
#   bash tests/e2e/stack.sh up [화면 폴더]   DB 를 새로 만들고 모두 띄운다(기본 화면 폴더: StowbaseFront/out)
#                                            테넌트는 호스트(acme.localhost)로 가린다. E2E_TENANT_MODE=PATH 이면 경로(/t/acme)로 가린다
#   bash tests/e2e/stack.sh web [화면 폴더]  nginx 만 다시 띄운다(화면만 바꿔 볼 때)
#   bash tests/e2e/stack.sh sso              키클록을 띄운다(keycloak.spec.ts 용, 없으면 그 테스트만 건너뛴다)
#   bash tests/e2e/stack.sh mail             메일 서버(Mailpit)를 띄운다(mail.spec.ts 용)
#   bash tests/e2e/stack.sh office           웹오피스(씽크프리 오피스 시험판)를 띄운다(office.spec.ts 용, up 다음에. 이미지 6.5GB·메모리 4GB)
#   bash tests/e2e/stack.sh down             백엔드·nginx·Redis·Kafka·메일·웹오피스를 내린다(DB·스토리지·키클록 컨테이너는 둔다)
# 먼저: (StowbaseAPI) ./gradlew bootJar, (StowbaseFront) npm run build
set -euo pipefail

here=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
repo=$(cd "$here/../../.." && pwd)
api="$repo/StowbaseAPI"
nginx="$repo/StowbaseInstaller/compose/stowbase/template/nginx"
work=${E2E_WORK_DIR:-${TMPDIR:-/tmp}/stowbase-e2e}
api_port=${E2E_API_PORT:-18081}
web_port=${E2E_WEB_PORT:-18080}
redis_port=${E2E_REDIS_PORT:-16379}
kafka_port=${E2E_KAFKA_PORT:-19092}
office_port=${E2E_OFFICE_PORT:-18085}
mail_port=${E2E_MAIL_PORT:-18025}
smtp_port=${E2E_SMTP_PORT:-11025}
java=${E2E_JAVA:-java}
compose=(docker compose -f "$api/docker-compose.local.yml")
mkdir -p "$work"

# TCP 로 붙는다 — 빈 볼륨에서 처음 뜰 때 잠깐 도는 초기화용 서버는 소켓만 열어, 소켓으로 보면 준비된 것처럼 보인다
psql() { "${compose[@]}" exec -T postgres psql -h 127.0.0.1 -v ON_ERROR_STOP=1 -q -U stowbase "$@"; }

wait_for() { # wait_for <설명> <초> <명령...>
    local name=$1 limit=$2
    shift 2
    for _ in $(seq "$limit"); do "$@" >/dev/null 2>&1 && return; sleep 1; done
    echo "[ERROR] $name 이(가) ${limit}초 안에 뜨지 않았다" >&2
    exit 1
}

stop_api() {
    [ -f "$work/api.pid" ] || return 0
    local pid
    pid=$(cat "$work/api.pid")
    rm -f "$work/api.pid"
    # 번호가 다른 프로세스에 다시 쓰였을 수 있다 — 이 스택의 백엔드일 때만 끈다
    ps -o args= -p "$pid" 2>/dev/null | grep -qF "$work/e2e.properties" || return 0
    kill "$pid"
    for _ in $(seq 60); do kill -0 "$pid" 2>/dev/null || return 0; sleep 0.5; done
    echo "[ERROR] 백엔드(pid $pid)가 30초 안에 끝나지 않았다" >&2
    exit 1
}

# DB 처럼 `up` 마다 비운다 — 앞서 띄운 스택의 이벤트가 새 DB 의 같은 번호로 처리되지 않게
start_kafka() {
    docker rm -f stowbase-e2e-kafka >/dev/null 2>&1 || true
    docker run -d --name stowbase-e2e-kafka -p "127.0.0.1:$kafka_port:$kafka_port" \
        -e KAFKA_NODE_ID=1 \
        -e KAFKA_PROCESS_ROLES=broker,controller \
        -e KAFKA_LISTENERS="PLAINTEXT://:$kafka_port,CONTROLLER://:9093" \
        -e KAFKA_ADVERTISED_LISTENERS="PLAINTEXT://localhost:$kafka_port" \
        -e KAFKA_CONTROLLER_LISTENER_NAMES=CONTROLLER \
        -e KAFKA_LISTENER_SECURITY_PROTOCOL_MAP=CONTROLLER:PLAINTEXT,PLAINTEXT:PLAINTEXT \
        -e KAFKA_CONTROLLER_QUORUM_VOTERS=1@localhost:9093 \
        -e KAFKA_OFFSETS_TOPIC_REPLICATION_FACTOR=1 \
        -e KAFKA_GROUP_INITIAL_REBALANCE_DELAY_MS=0 \
        "${E2E_KAFKA_IMAGE:-apache/kafka:4.1.1}" >/dev/null
    wait_for Kafka 60 docker exec stowbase-e2e-kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server "localhost:$kafka_port" --list
}

start_api() {
    local jar
    jar=$(ls -t "$api"/build/libs/*.jar 2>/dev/null | grep -v -- '-plain' | head -1)
    [ -n "$jar" ] || { echo '[ERROR] jar 없음 — StowbaseAPI 에서 ./gradlew bootJar' >&2; exit 1; }
    "${compose[@]}" up -d postgres rustfs
    wait_for PostgreSQL 60 psql -d postgres -c 'select 1'
    psql -d postgres -c 'drop database if exists stowbase_e2e with (force)' -c 'create database stowbase_e2e'
    docker rm -f stowbase-e2e-redis >/dev/null 2>&1 || true
    docker run -d --name stowbase-e2e-redis -p "127.0.0.1:$redis_port:6379" redis:7.4-alpine >/dev/null
    wait_for Redis 20 docker exec stowbase-e2e-redis redis-cli ping
    start_kafka
    # 로컬 기본값(.env.example)에 E2E 용 값만 덮어쓴다. OpenSearch 는 열리지 않는 주소로 — 번호가 겹치는 개발 색인을 고치거나 지우지 않게
    { cat "$api/.env.example"; cat <<ENV

STOWBASE_DATABASE_NAME=stowbase_e2e
STOWBASE_STORAGE_BUCKET_NAME=stowbase-e2e
STOWBASE_FRONT_BASE_URL=http://localhost:$web_port
app.front.port=$web_port
STOWBASE_CORS_ALLOWED_ORIGINS=http://localhost:$web_port
STOWBASE_LICENSE_ENFORCEMENT_ENABLED=false
STOWBASE_REST_CLIENT_TRACE_ENABLED=false
STOWBASE_SCHEDULER_BATCH_ENABLED=true
STOWBASE_MANAGEMENT_PORT=$((api_port + 10))
GOVERNANCE_AUDIT_ENABLED=false
STOWBASE_REDIS_HOST=localhost
STOWBASE_REDIS_PORT=$redis_port
STOWBASE_KAFKA_BOOTSTRAP_SERVERS=localhost:$kafka_port
STOWBASE_OPENSEARCH_URL=http://localhost:1
STOWBASE_RATE_LIMIT_ENABLED=false
STOWBASE_OAUTH2_REGISTRATION_PER_IP_LIMIT=1000
decorator.datasource.enabled=false
tenant.resolution-mode=${E2E_TENANT_MODE:-SUBDOMAIN}
server.port=$api_port
ENV
    } > "$work/e2e.properties"
    # 환경변수는 설정 파일보다 우선한다 — 셸에 export 된 개발 DB·스토리지 값이 섞이지 않게 지우고 띄운다
    local clean=()
    while IFS= read -r name; do clean+=(-u "$name"); done < <(compgen -e | grep -E '^(STOWBASE|SPRING|GOVERNANCE|SERVER|TENANT|LOGGING|MANAGEMENT)_' || true)
    (cd "$work" && exec env "${clean[@]}" setsid nohup "$java" -Dspring.config.import="file:$work/e2e.properties" -jar "$jar") > "$work/api.log" 2>&1 &
    echo $! > "$work/api.pid"
    local pid=$!
    for _ in $(seq 180); do
        curl -fs -o /dev/null "http://localhost:$api_port/api/v1/auth/login-config" && break
        kill -0 "$pid" 2>/dev/null || { grep -v '^\s*at ' "$work/api.log" | tail -20 >&2; echo "[ERROR] 백엔드 기동 실패 — $work/api.log" >&2; exit 1; }
        sleep 1
    done
    # Flyway 시드 계정(admin·superadmin)은 비밀번호를 모른다 — 테스트 값 'LoadTest!2026' 으로 맞춘다(k6/seed-admin.sql 과 같은 해시)
    psql -d stowbase_e2e <<'SQL'
UPDATE tb_user
   SET enc_pwd = '{bcrypt}$2a$10$5OowjmKjmx501v0bYtTsjOe6RGu/59s3J94gPcWMbGR/SRqxUInVW', login_failure_count = 0
 WHERE enc_pwd IS NOT NULL;
SQL
}

start_web() {
    local html
    html=$(cd "${1:-$repo/StowbaseFront/out}" && pwd)
    docker rm -f stowbase-e2e-web stowbase-e2e-api >/dev/null 2>&1 || true
    docker network create stowbase-e2e >/dev/null 2>&1 || true
    # nginx 설정은 compose 서비스명 stowbase:8080 을 본다 — 호스트의 jar 로 TCP 만 넘기는 중계를 그 이름으로 둔다
    printf 'events {}\nstream { server { listen 8080; proxy_pass host.docker.internal:%s; } }\n' "$api_port" > "$work/relay.conf"
    docker run -d --name stowbase-e2e-api --network stowbase-e2e --network-alias stowbase \
        --add-host host.docker.internal:host-gateway \
        -v "$work/relay.conf:/etc/nginx/nginx.conf:ro" nginx:1.28-alpine >/dev/null
    docker run -d --name stowbase-e2e-web --network stowbase-e2e --network-alias acme.localhost -p "$web_port:80" \
        -v "$nginx/conf.d:/etc/nginx/conf.d:ro" -v "$nginx/stowbase:/etc/nginx/stowbase-src:ro" \
        -v "$nginx/15-stowbase-frame-ancestors.sh:/frame-ancestors.sh:ro" \
        -v "$html:/usr/share/nginx/html:ro" --entrypoint sh nginx:1.28-alpine \
        -c 'cp -r /etc/nginx/stowbase-src /etc/nginx/stowbase && sh /frame-ancestors.sh && exec nginx -g "daemon off;"' >/dev/null
    wait_for nginx 20 curl -fs "http://localhost:$web_port/login/"
    wait_for '백엔드 프록시' 20 curl -fs "http://localhost:$web_port/api/v1/auth/login-config"
    echo "[OK] http://localhost:$web_port ← $html"
}

start_mail() {
    docker rm -f stowbase-e2e-mail >/dev/null 2>&1 || true
    docker run -d --name stowbase-e2e-mail -p "127.0.0.1:$mail_port:8025" -p "127.0.0.1:$smtp_port:1025" \
        -e MP_SMTP_AUTH_ACCEPT_ANY=1 -e MP_SMTP_AUTH_ALLOW_INSECURE=1 \
        "${E2E_MAIL_IMAGE:-ghcr.io/axllent/mailpit:v1.27}" >/dev/null
    wait_for 메일 20 curl -fs "http://localhost:$mail_port/api/v1/info"
}

# 웹오피스는 문서를 nginx 를 거쳐 드라이브에서 읽고 쓴다. 토큰·시크릿은 support/office.ts 와 같은 테스트 값이다
start_office() {
    docker network inspect stowbase-e2e >/dev/null 2>&1 || { echo '[ERROR] 먼저 stack.sh up' >&2; exit 1; }
    docker rm -f stowbase-e2e-office >/dev/null 2>&1 || true
    local tenant=acme.localhost
    [ "${E2E_TENANT_MODE:-SUBDOMAIN}" = PATH ] && tenant=stowbase-e2e-web/t/acme
    docker run -d --name stowbase-e2e-office --network stowbase-e2e -p "127.0.0.1:$office_port:8070" \
        -e TFO_DOCUMENT_OPEN_AUTH_MODE=ticket \
        -e TFO_DOCUMENT_OPEN_TICKET_ISSUE_SERVICE_TOKEN=e2e-office-ticket-service-token-0001 \
        -e TFO_DOCUMENT_OPEN_TICKET_JWT_SECRET=e2e-office-ticket-jwt-secret-0123456789abcdef \
        -e TFO_DOCUMENT_OPEN_TICKET_JWT_ISSUER=tfo-e2e \
        -e TFO_DOCUMENT_OPEN_TICKET_JWT_AUDIENCE=tfo-e2e \
        -e TFO_BROWSER_SESSION_COOKIE_SECURE=false \
        -e TFO_BROWSER_SESSION_COOKIE_SAME_SITE=Lax \
        -e TFO_ADAPTERS_1_NAME=stowbase-e2e \
        -e TFO_ADAPTERS_1_TYPE=httpStorage \
        -e TFO_ADAPTERS_1_HTTP_STORAGE_NAME=stowbase-e2e \
        -e TFO_ADAPTERS_1_HTTP_STORAGE_ENDPOINT_URL="http://$tenant/api/v1" \
        -e TFO_ADAPTERS_1_HTTP_STORAGE_REQUEST_JWT_SECRET=e2e-http-storage-request-secret-0123456789 \
        "${E2E_OFFICE_IMAGE:-thinkfree/office-single-node-trial:latest}" >/dev/null
    wait_for 웹오피스 180 curl -fs "http://localhost:$office_port/cloud-office/"
}

case "${1:-}" in
    # 웹오피스는 문서 번호로 캐시한다 — DB 를 새로 만들면 번호가 겹치므로 함께 내린다
    up) docker rm -f stowbase-e2e-office >/dev/null 2>&1 || true; stop_api; start_api; start_web "${2:-}" ;;
    web) start_web "${2:-}" ;;
    sso)
        "${compose[@]}" --profile sso up -d keycloak
        wait_for 키클록 120 curl -fs http://localhost:8180/realms/master
        ;;
    mail) start_mail ;;
    office) start_office ;;
    down) stop_api; docker rm -f stowbase-e2e-web stowbase-e2e-api stowbase-e2e-redis stowbase-e2e-kafka stowbase-e2e-mail stowbase-e2e-office >/dev/null 2>&1 || true; docker network rm stowbase-e2e >/dev/null 2>&1 || true ;;
    *) sed -n '2,13p' "$0"; exit 1 ;;
esac
