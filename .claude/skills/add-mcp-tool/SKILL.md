---
name: add-mcp-tool
description: Stowbase MCP 서버에 새 도구(@Tool)를 추가하거나 기존 MCP 도구의 권한·scope·파라미터를 바꿀 때 사용.
---

# MCP 도구 추가

도구 클래스는 `StowbaseAPI/src/main/java/com/stowbase/mcp/tool/` 에 있다(예: `StowbaseStarredTools`, `AdminUserTools`).

1. **비즈니스 로직은 새로 짜지 않는다.** 웹 API 가 쓰는 application 유스케이스·서비스를 그대로 호출한다.
2. **웹 컨트롤러의 `@CheckResourcePermission` AOP 는 MCP 경로에 적용되지 않는다.** 리소스를 다루는 도구는 본문에서 같은 검사를 직접 호출한다.
   ```java
   // 웹 API 의 @CheckResourcePermission(VIEW) 와 동일한 검사
   resourcePermissionService.checkPermission(SharePermissionType.VIEW, resourceSeq, ...);
   ```
   대응하는 웹 API 의 어노테이션 값(VIEW, EDIT, DOWNLOAD 등)과 같은 값을 쓴다. 이걸 빠뜨리면 권한 우회(P0).
3. 도구 클래스에 `@McpToolRole(RoleType.USER)` 또는 `@McpToolRole(RoleType.ADMIN)` 을 단다. **선언이 없으면 기본 거부**된다.
4. 상태를 바꾸는 도구(생성·수정·삭제·공유)는 메서드에 `@McpToolScope(OAuth2Scope.MCP_WRITE)` 를 단다.
5. `@Tool(name = "stowbase_동사_대상", description = ...)` 와 `@ToolParam(description = ...)` 은 AI 가 읽는 설명이다. 값의 출처(어느 도구 응답의 어느 필드인지), 형식, 기본값을 적는다.
6. 응답은 MapStruct 변환기(`mcp/tool/converter/`)로 전용 응답 record 를 만든다. 엔티티나 내부 Info 를 그대로 내보내지 않는다.
7. 권한이 없으면 실행하지 않고 거절 사유를 돌려준다(에이전트가 사용자에게 설명할 수 있게).
8. 테스트: 역할별 통과·거부, `mcp:write` scope 없는 토큰 거부, 다른 테넌트·권한 없는 리소스 거부. 참고: `mcp/security/McpToolRoleAspectTest`.
9. `cd StowbaseAPI && ./gradlew test --tests '<관련 테스트>'` — 전체 테스트는 CI 가 돌린다
