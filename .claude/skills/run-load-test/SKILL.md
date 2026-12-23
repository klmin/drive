---
name: run-load-test
description: k6 부하 테스트를 돌리거나 성능 개선 전후를 비교·기록할 때 사용.
---

# 부하 테스트와 전후 비교

절차의 원본은 `observability/k6/PERF-TEST-RUNBOOK.md` 다. 그 문서를 먼저 읽고 따른다.

1. 관측 스택과 부하 테스트 DB·스토리지를 띄운다(`docker compose --profile loadtest up -d`). 환경 이름(`STOWBASE_ENV` 와 `OTEL_RESOURCE_ATTRIBUTES`)은 두 곳에 같은 값.
2. **전후 비교는 같은 부하 프로필(VU·TPS·시간·데이터)로만 한다.** 조건이 다른 두 결과는 비교 수치로 쓰지 않는다(VU 18 과 12 를 섞어 비교했다가 문서에서 뺀 적이 있다).
3. 한 번에 한 가지만 바꾼다(설정 하나, 인덱스 하나).
4. 회차마다 새 `-TestId` 를 쓴다. 결과는 `observability/k6/results/<날짜>-<TestId>/` 에 남기고, 실행 인자와 바꾼 내용을 함께 적는다.
5. 수치를 보고할 때는 p95·실패 수와 함께 **무엇과 비교한 값인지**(전부 저장 대비인지, 바꾸기 전 대비인지)를 적는다.
6. 원인을 추정한 부분은 "추정"이라고 쓴다(스레드 덤프·실행 계획 같은 근거가 없으면).
