package com.thinkfree.drive.mcp.tool;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.verifyNoInteractions;

import com.thinkfree.drive.api.v1.admin.auditlog.usecase.AuditLogQueryUseCase;
import com.thinkfree.drive.application.admin.user.AdminUserImportUseCase;
import com.thinkfree.drive.application.admin.user.AdminUserQueryUseCase;
import com.thinkfree.drive.application.admin.user.AdminUserUseCase;
import com.thinkfree.drive.global.enums.AuthSource;
import com.thinkfree.drive.global.security.CustomUserDetails;
import com.thinkfree.drive.global.security.UserDetailDto;
import com.thinkfree.drive.mcp.support.McpToolResult;
import com.thinkfree.drive.mcp.tool.converter.AdminUserToolConverter;
import com.thinkfree.drive.mcp.tool.request.UserUpsertToolItem;
import com.thinkfree.drive.user.enums.RoleType;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

/** MCP 도구는 Bean Validation 을 거치지 않는다 — 이름 길이를 도구가 직접 막는지 본다 */
@DisplayName("MCP 관리자 도구 — 사용자 이름은 50자까지")
class AdminToolsUserNameLengthTest {

    private final AdminUserUseCase userUseCase = mock();
    private final AdminUserImportUseCase importUseCase = mock();
    private final AdminUserQueryUseCase queryUseCase = mock();
    private final AdminUserToolConverter converter = mock();
    private final ObjectProvider<AuditLogQueryUseCase> auditLogs = mock();
    private final AdminTools tools = new AdminTools(userUseCase, queryUseCase, converter);
    private final AdminUserTools userTools =
            new AdminUserTools(userUseCase, queryUseCase, importUseCase, converter, auditLogs);

    @BeforeEach
    void authenticate() {
        var details = new CustomUserDetails(new UserDetailDto(
                10,
                "admin@test.com",
                "admin",
                RoleType.ADMIN.getAuthority(),
                AuthSource.EXTERNAL,
                1,
                null,
                Set.of(RoleType.ADMIN)));
        SecurityContextHolder.getContext()
                .setAuthentication(new UsernamePasswordAuthenticationToken(details, "", details.getAuthorities()));
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void 등록() {
        verify(
                userUseCase,
                name -> tools.registerUser("new@test.com", "Test1234!", name, 1L, List.of(RoleType.USER), null, null));
    }

    @Test
    void 수정() {
        verify(userUseCase, name -> tools.updateUser(1, name, 1L, "82", "1012345678", false, List.of(RoleType.USER)));
    }

    @Test
    void 일괄_등록() {
        verify(
                importUseCase,
                name -> userTools.bulkUpsertUsers(List.of(new UserUpsertToolItem(
                        null, "new@test.com", "Test1234!", name, 1L, List.of(RoleType.USER), null, null))));
    }

    private static void verify(Object useCase, Function<String, McpToolResult<?>> tool) {
        assertThat(tool.apply("가".repeat(51)).error()).contains("최대 50자");
        assertThat(tool.apply("😀".repeat(51)).error()).contains("최대 50자입니다: 51자");
        verifyNoInteractions(useCase);
        assertThat(tool.apply("가".repeat(50)).error()).isNull();
        assertThat(tool.apply("😀".repeat(50)).error()).isNull();
        assertThat(mockingDetails(useCase).getInvocations()).isNotEmpty();
    }
}
