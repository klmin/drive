#!/bin/bash
# k6 한 번 + 2초 서버 지표 샘플링(기록용 원본) — 2026-11-27-upload-limit/run-k6.sh 의 Linux 판(2026-12-11 클라우드 컨테이너, k6 v1.2.0 바이너리).
#   사용: run-k6-linux.sh <라벨> <스크립트> [k6 인자...]   예) run-k6-linux.sh after-upload upload.js -e PROFILE=stress -e THINK=0
OUT=${OUT:-./out}; K6=${K6:-k6}; DIR=${DIR:-$(dirname "$0")/../..}
LABEL=$1; SCRIPT=$2; shift 2
mkdir -p $OUT
( while true; do
    m=$(curl -s -m 2 localhost:8091/actuator/prometheus)
    g() { echo "$m" | awk -v p="$1" -v f="$2" '(index($0,p"{")==1 || index($0,p" ")==1) && (f=="" || index($0,f)) {s+=$NF; n++} END{if(n) printf "%.4g", s; else printf "-"}'; }
    echo "$(date +%T) busy=$(g tomcat_threads_busy_threads) upload=$(g drive_upload_body_active) uprej=$(g drive_upload_body_rejected_total) hikari=$(g hikaricp_connections_active)/$(g hikaricp_connections_pending) leased=$(g drive_s3_http_leased_max) pending=$(g drive_s3_http_pending_max) acqto=$(g drive_s3_http_acquire_timeout_total) cpu=$(g process_cpu_usage) heap=$(echo "$m" | awk '/^jvm_memory_used_bytes\{.*area="heap"/ {s+=$NF} END{printf "%.0f", s/1048576}')"
    sleep 2
  done ) > $OUT/sample-$LABEL.log 2>&1 &
SP=$!
timeout 900 $K6 run --quiet --no-color -e BASE_URL=http://localhost:8082 -e TESTID=$LABEL --summary-export $OUT/summary-$LABEL.json "$@" $DIR/$SCRIPT > $OUT/k6-$LABEL.out 2>&1
echo "exit=$?" >> $OUT/k6-$LABEL.out
kill $SP 2>/dev/null
echo "$LABEL done $(date +%T)"
