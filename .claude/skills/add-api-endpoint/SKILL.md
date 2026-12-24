---
name: add-api-endpoint
description: StowbaseAPI 에 REST API(컨트롤러 메서드)를 추가하거나 기존 API 의 파라미터·권한·응답을 바꿀 때 사용.
---

# REST API 추가

1. 컨트롤러는 `StowbaseAPI/src/main/java/com/stowbase/drive/adapter/in/web/<도메인>/controller/` 에 둔다. 응답은 `ApiResponse<T>`. 경로는 `/api` 아래에 둔다 — 밖에 두면 설치본 nginx(`StowbaseInstaller/compose/stowbase/template/nginx/conf.d/stowbase.conf`)의 백엔드 경로 정규식에도 넣어야 한다(`NginxBackendPathsTest`).
2. **권한과 테넌트를 먼저 정한다.** 빠지면 P0(AGENTS.md 보안 체크리스트).
   - 리소스(파일·폴더 등)를 다루면 `@CheckResourcePermission(value = SharePermissionType.XXX, ...)` 를 단다. 기존 예: `drive/adapter/in/web/file/controller/FileController.java`.
   - 관리자 API 에서 사용자 ID 를 받으면 `@TenantUser` 로 같은 테넌트인지 검증한다. 예: `AdminUserController`.
   - 관리자 전용 경로가 Security 설정에서 실제로 보호되는지 확인한다.
3. 비즈니스 로직은 `application` 계층 유스케이스에 둔다. 컨트롤러에서 리포지토리를 직접 부르지 않는다.
4. 같은 기능을 MCP 에도 열어야 하면 `add-mcp-tool` 스킬을 따른다(웹 권한 AOP 가 MCP 에는 안 걸린다).
5. 파라미터 설명은 `@ParameterDoc` 로 단다(외부 공개 문서와 플레이그라운드에 그대로 나간다).
6. 테스트: 정상, 권한 없음(403), 다른 테넌트 리소스 거부, 잘못된 입력(400).
7. OpenAPI 문서를 갱신해 같은 커밋에 넣는다(DB·Redis 불필요):
   ```bash
   cd StowbaseAPI && ./gradlew openapiExport
   ```
   `docs/openapi/stowbase-api.json`, `stowbase-public-api.json` 이 바뀐다. 이 JSON 은 손으로 고치지 않는다(훅이 막는다). 빠뜨리면 `./gradlew test` 의 `OpenApiExportTest` 가 실패한다(CI).
8. `cd StowbaseAPI && ./gradlew test --tests '*OpenApiExportTest' --tests '<관련 테스트>'` — 전체 테스트는 CI 가 돌린다
