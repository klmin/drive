# Stowbase 화면(정적 export)과 백엔드 프록시. 설계: docs/design/front-separation.md
# 화면 파일은 ./html 에 미리 넣는다(stage-web.sh) — stowbase 이미지가 jar 를 data/service 에 넣는 것과 같은 방식
FROM nginx:1.28-alpine

RUN rm -f /etc/nginx/conf.d/default.conf
COPY conf.d/ /etc/nginx/conf.d/
COPY stowbase/  /etc/nginx/stowbase/
COPY 15-stowbase-frame-ancestors.sh /docker-entrypoint.d/
COPY html/   /usr/share/nginx/html/
# stage-web.sh 를 빼먹으면 화면이 전부 404 인 이미지가 만들어진다 — 여기서 막는다
RUN for f in index.html 404.html intellect/index.html; do \
      [ -f "/usr/share/nginx/html/$f" ] || { echo "html/$f 없음 — 먼저 stage-web.sh 를 실행한다(README.md)" >&2; exit 1; }; \
    done
RUN chmod +x /docker-entrypoint.d/15-stowbase-frame-ancestors.sh
