#!/bin/bash
# =====================================================================================
# PostgreSQL 공식 이미지 최초 기동 훅(/docker-entrypoint-initdb.d) — 데이터 디렉터리가 비어 있을 때 한 번만 실행된다.
#   슈퍼유저(POSTGRES_USER)로 앱 계정·DB 만 만든다.
#   테이블·기초 데이터는 Stowbase 앱이 기동할 때 Flyway(StowbaseAPI db/migration)가 만든다 — 여기서 initialize.sql 을 실행하지 않는다.
#   라이선스·office 연결 값은 앱의 InitialSetupRunner 가 넣는다(env.sh 의 STOWBASE_INITIAL_*).
# 변수는 template/database/postgres/.env (STOWBASE_DB_NAME·STOWBASE_DB_USER·STOWBASE_DB_PASSWORD).
# =====================================================================================
set -euo pipefail

: "${STOWBASE_DB_NAME:?STOWBASE_DB_NAME 이 비어 있다}"
: "${STOWBASE_DB_USER:?STOWBASE_DB_USER 이 비어 있다}"
: "${STOWBASE_DB_PASSWORD:?STOWBASE_DB_PASSWORD 이 비어 있다}"

psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname postgres \
     -v stowbase_db="$STOWBASE_DB_NAME" -v stowbase_user="$STOWBASE_DB_USER" -v stowbase_password="$STOWBASE_DB_PASSWORD" <<'SQL'
CREATE ROLE :"stowbase_user" LOGIN PASSWORD :'stowbase_password';
CREATE DATABASE :"stowbase_db" OWNER :"stowbase_user" ENCODING 'UTF8';
SQL
