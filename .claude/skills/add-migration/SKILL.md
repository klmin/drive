---
name: add-migration
description: DB 스키마(테이블·컬럼·인덱스·제약)를 바꾸거나 Flyway 마이그레이션 파일을 추가할 때 사용. jOOQ 생성 코드 재생성까지 포함한다.
---

# Flyway 마이그레이션 추가

1. `StowbaseAPI/src/main/resources/db/migration/` 의 마지막 번호를 확인하고 `V{다음 번호}__설명.sql` 을 새로 만든다.
   - **main 에 이미 있는 V 파일은 고치지 않는다.** 운영 DB 에 적용됐을 수 있어 체크섬이 어긋나면 기동이 실패한다. PreToolUse 훅(`guard-files.sh`)이 막는다. 사람이 꼭 고쳐야 한다고 하면 `STOWBASE_ALLOW_MIGRATION_EDIT=1` 로 허용한다(적용된 DB 는 `flyway repair` 필요).
   - 내 브랜치에서 새로 만든, 아직 main 에 없는 파일은 고쳐도 된다.
2. 큰 테이블 인덱스는 잠금 시간을 고려한다. `tb_resource` 는 파티션 테이블이라 `CREATE INDEX CONCURRENTLY` 를 쓸 수 없어 만드는 동안 쓰기가 막힌다. 파일 상단 주석에 이유·측정값·주의 사항을 적는다(V8·V9 형식).
3. jOOQ 생성 코드를 다시 만든다. **Docker 가 필요하다**(Testcontainers 로 임시 PG 18 을 띄워 전체 마이그레이션을 적용한 뒤 생성).
   ```bash
   cd StowbaseAPI && ./gradlew jooqCodegen
   ```
4. 바뀐 `StowbaseAPI/src/main/jooq/` 생성 코드를 (훅이 직접 수정을 막는다) **마이그레이션과 같은 커밋**에 넣는다. 생성 코드는 손으로 고치지 않는다.
5. 테넌트 데이터 테이블이면 테넌트 식별자 컬럼과 그 컬럼을 앞에 둔 인덱스가 있는지 확인한다(AGENTS.md P0).
6. 검증(`jooqVerify` 는 커밋할 생성 코드가 재생성 결과와 같은지 본다 — 재생성을 잊으면 여기서 실패한다):
   ```bash
   cd StowbaseAPI && ./gradlew test jooqVerify
   ```
