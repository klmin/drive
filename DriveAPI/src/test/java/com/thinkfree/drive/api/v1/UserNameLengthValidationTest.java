package com.thinkfree.drive.api.v1;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.thinkfree.drive.api.v1.admin.converter.AdminRequestConverter;
import com.thinkfree.drive.api.v1.admin.converter.AdminResponseConverter;
import com.thinkfree.drive.api.v1.admin.user.controller.AdminUserController;
import com.thinkfree.drive.api.v1.admin.user.converter.AdminUserRequestConverter;
import com.thinkfree.drive.api.v1.admin.user.converter.AdminUserResponseConverter;
import com.thinkfree.drive.api.v1.auth.sso.controller.SsoController;
import com.thinkfree.drive.api.v1.auth.sso.usecase.SsoUseCase;
import com.thinkfree.drive.api.v1.superadmin.tenant.controller.SuperAdminTenantController;
import com.thinkfree.drive.api.v1.superadmin.tenant.usecase.SuperAdminTenantUseCase;
import com.thinkfree.drive.application.admin.user.AdminUserImportUseCase;
import com.thinkfree.drive.application.admin.user.AdminUserQueryUseCase;
import com.thinkfree.drive.application.admin.user.AdminUserUseCase;
import com.thinkfree.drive.auth.cookie.AuthCookieManager;
import com.thinkfree.drive.auth.cookie.AuthCookieProperty;
import com.thinkfree.drive.global.exception.ApiGlobalExceptionHandler;
import com.thinkfree.drive.global.exception.GlobalErrorCode;
import com.thinkfree.drive.global.security.CustomUserDetails;
import java.util.Locale;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

/**
 * 사용자 이름은 tb_user.user_name varchar(20) 에 저장된다. 길이 검증이 빠지면 21자 이상이 DB 오류(500)로 나간다.
 * 이름을 받는 웹 진입점 전부가 유스케이스를 부르기 전에 400 으로 거르는지 본다.
 */
@DisplayName("사용자 이름 길이 검증(20자)")
class UserNameLengthValidationTest {

    private static final int COLUMN_LENGTH = 20;

    private final AdminUserUseCase adminUserUseCase = mock(AdminUserUseCase.class);
    private final AdminUserImportUseCase adminUserImportUseCase = mock(AdminUserImportUseCase.class);
    private final SuperAdminTenantUseCase tenantUseCase = mock(SuperAdminTenantUseCase.class);
    private final SsoUseCase ssoUseCase = mock(SsoUseCase.class);
    private MockMvc mockMvc;

    enum EntryPoint {
        REGISTER("un") {
            @Override
            AbstractMockHttpServletRequestBuilder<?> request(String name) {
                return multipart("/api/v1/admins/users")
                        .param("ui", "user@example.com")
                        .param("encPwd", "Test1234!")
                        .param("un", name)
                        .param("tq", "1024")
                        .param("roles", "USER");
            }
        },
        UPDATE("un") {
            @Override
            AbstractMockHttpServletRequestBuilder<?> request(String name) {
                return multipart(HttpMethod.PATCH, "/api/v1/admins/users/10")
                        .param("un", name)
                        .param("tq", "1024");
            }
        },
        BULK_UPSERT("users[0].un") {
            @Override
            AbstractMockHttpServletRequestBuilder<?> request(String name) {
                return json("/api/v1/admins/users/bulk", """
                        {"users":[{"us":10,"un":"%s","tq":1024}]}""".formatted(name));
            }
        },
        TENANT_CREATE("n") {
            @Override
            AbstractMockHttpServletRequestBuilder<?> request(String name) {
                return json("/api/v1/super-admin/tenants", """
                        {"tn":"tenant","sd":"tenant","bs":1,"e":"admin@example.com","n":"%s","p":"Test1234!","tq":1024}""".formatted(name));
            }
        },
        SSO_SIGNUP("n") {
            @Override
            AbstractMockHttpServletRequestBuilder<?> request(String name) {
                return json("/api/v1/auth/sso/signup", """
                        {"e":"user@example.com","n":"%s","st":"token"}""".formatted(name));
            }
        };

        private final String field;

        EntryPoint(String field) {
            this.field = field;
        }

        abstract AbstractMockHttpServletRequestBuilder<?> request(String name);

        private static AbstractMockHttpServletRequestBuilder<?> json(String url, String body) {
            return post(url).contentType(MediaType.APPLICATION_JSON).content(body);
        }
    }

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(
                        new AdminUserController(
                                adminUserUseCase,
                                mock(AdminUserRequestConverter.class),
                                mock(AdminUserResponseConverter.class),
                                mock(AdminUserQueryUseCase.class),
                                adminUserImportUseCase,
                                mock(AdminRequestConverter.class),
                                mock(AdminResponseConverter.class)),
                        new SuperAdminTenantController(tenantUseCase),
                        new SsoController(ssoUseCase, mock(AuthCookieManager.class), mock(AuthCookieProperty.class)))
                .setControllerAdvice(new ApiGlobalExceptionHandler())
                .setCustomArgumentResolvers(new LoginUserResolver())
                .build();
    }

    @ParameterizedTest
    @EnumSource(EntryPoint.class)
    @DisplayName("21자 → 400, 유스케이스 호출 안 함")
    void tooLong(EntryPoint entryPoint) throws Exception {
        mockMvc.perform(entryPoint.request("가".repeat(COLUMN_LENGTH + 1)).locale(Locale.KOREAN))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value(GlobalErrorCode.VALIDATION_ERROR.getErrorCode()))
                .andExpect(jsonPath("$.message")
                        .value(allOf(
                                containsString("field=" + entryPoint.field), containsString("최대 20자까지 입력할 수 있습니다."))));

        verifyNoInteractions(adminUserUseCase, adminUserImportUseCase, tenantUseCase, ssoUseCase);
    }

    @ParameterizedTest
    @EnumSource(EntryPoint.class)
    @DisplayName("20자 → 검증을 통과해 유스케이스까지 간다")
    void maxLength(EntryPoint entryPoint) {
        assertReachesUseCase(entryPoint, "가".repeat(COLUMN_LENGTH));
    }

    @ParameterizedTest
    @EnumSource(EntryPoint.class)
    @DisplayName("이모지가 든 20자 → DB 처럼 코드 포인트로 세어 통과한다")
    void maxLengthWithSupplementaryCharacter(EntryPoint entryPoint) {
        assertReachesUseCase(entryPoint, "가".repeat(COLUMN_LENGTH - 1) + "😀");
    }

    private void assertReachesUseCase(EntryPoint entryPoint, String name) {
        try {
            mockMvc.perform(entryPoint.request(name));
        } catch (Exception ignored) {
            // 유스케이스가 목이라 응답을 만들다 실패할 수 있다 — 여기서는 호출 여부만 본다
        }

        assertThat(Stream.of(adminUserUseCase, adminUserImportUseCase, tenantUseCase, ssoUseCase)
                        .mapToInt(useCase ->
                                mockingDetails(useCase).getInvocations().size())
                        .sum())
                .isPositive();
    }

    @ParameterizedTest
    @CsvSource({"ko,최대 20자까지 입력할 수 있습니다.", "en,Enter up to 20 characters.", "es,Introduzca un máximo de 20 caracteres."
    })
    @DisplayName("메시지는 요청 언어를 따른다")
    void localizedMessage(String language, String message) throws Exception {
        mockMvc.perform(EntryPoint.REGISTER
                        .request("a".repeat(COLUMN_LENGTH + 1))
                        .locale(Locale.forLanguageTag(language)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString(message)));
    }

    private static class LoginUserResolver implements HandlerMethodArgumentResolver {
        @Override
        public boolean supportsParameter(MethodParameter parameter) {
            return parameter.getParameterType() == CustomUserDetails.class;
        }

        @Override
        public Object resolveArgument(
                MethodParameter parameter,
                ModelAndViewContainer container,
                NativeWebRequest request,
                WebDataBinderFactory binderFactory) {
            return mock(CustomUserDetails.class);
        }
    }
}
