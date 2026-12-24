package com.stowbase.identity.user.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.stowbase.common.StowbaseIntegrationTest;
import com.stowbase.common.csv.annotation.CsvField;
import com.stowbase.common.csv.exception.CsvException;
import com.stowbase.common.csv.model.CsvFieldMeta;
import com.stowbase.common.csv.validation.converter.CsvStringTypeHandler;
import com.stowbase.identity.adapter.in.web.admin.request.AdminUserUpdateRequest;
import com.stowbase.identity.adapter.in.web.admin.request.UserRegisterRequest;
import com.stowbase.identity.adapter.in.web.admin.user.request.AdminUserBulkUpsertRequest;
import com.stowbase.identity.adapter.in.web.auth.sso.request.SsoSignupRequest;
import com.stowbase.identity.adapter.in.web.superadmin.tenant.request.SuperAdminTenantCreateRequest;
import com.stowbase.identity.application.admin.csv.AdminUserCsvImportRow;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** 이름이 컬럼보다 길면 DB 오류(500)가 나므로 이름을 받는 입력이 모두 컬럼 길이까지만 받는지 본다 */
@StowbaseIntegrationTest
@DisplayName("사용자 이름 길이")
class UserNameLengthTest {

    private static final int COLUMN_LENGTH = 50;
    private static final Validator VALIDATOR =
            Validation.buildDefaultValidatorFactory().getValidator();

    @Autowired
    private JdbcTemplate jdbc;

    @ParameterizedTest(name = "{0}")
    @MethodSource("requests")
    void 컬럼_길이까지만_받는다(String field, Function<String, Object> request) {
        assertThat(violations(request.apply("가".repeat(COLUMN_LENGTH)))).doesNotContain(field);
        assertThat(violations(request.apply("가".repeat(COLUMN_LENGTH + 1)))).contains(field);
    }

    /** varchar 는 코드 포인트로 센다 — 이모지도 한 글자다 */
    @ParameterizedTest(name = "{0}")
    @MethodSource("requests")
    void 이모지도_한_글자로_센다(String field, Function<String, Object> request) {
        assertThat(violations(request.apply("😀".repeat(COLUMN_LENGTH)))).doesNotContain(field);
        assertThat(violations(request.apply("😀".repeat(COLUMN_LENGTH + 1)))).contains(field);
    }

    @Test
    void CSV_도_이모지를_한_글자로_센다() throws NoSuchFieldException {
        var handler = new CsvStringTypeHandler();
        var field = AdminUserCsvImportRow.class.getDeclaredField("userName");
        var meta = new CsvFieldMeta(field, "Name", 2, String.class, field.getAnnotation(CsvField.class));

        assertThatCode(() -> handler.validate("😀".repeat(COLUMN_LENGTH), meta)).doesNotThrowAnyException();
        assertThatThrownBy(() -> handler.validate("😀".repeat(COLUMN_LENGTH + 1), meta))
                .isInstanceOf(CsvException.class);
    }

    @Test
    void 컬럼은_이모지를_한_글자로_센다() {
        assertThat(jdbc.queryForObject(
                        "select char_length(cast(? as varchar(50)))", Integer.class, "😀".repeat(COLUMN_LENGTH)))
                .isEqualTo(COLUMN_LENGTH);
    }

    static Stream<Arguments> requests() {
        return Stream.of(
                request("un", name -> new UserRegisterRequest(null, null, name, null, null, null, null, null)),
                request("un", name -> new AdminUserUpdateRequest(name, null, null, null, null, null, null)),
                request(
                        "users[0].un",
                        name -> new AdminUserBulkUpsertRequest(List.of(new AdminUserBulkUpsertRequest.UserItem(
                                null, null, null, name, null, null, null, null)))),
                request(
                        "n",
                        name -> new SuperAdminTenantCreateRequest(
                                null, null, null, null, name, null, null, null, null, null)),
                request("n", name -> new SsoSignupRequest(null, name, null)));
    }

    @Test
    void 컬럼과_CSV_의_길이가_같다() throws NoSuchFieldException {
        assertThat(jdbc.queryForObject(
                        "select character_maximum_length from information_schema.columns"
                                + " where table_name = 'tb_user' and column_name = 'user_name'",
                        Integer.class))
                .isEqualTo(COLUMN_LENGTH);
        assertThat(AdminUserCsvImportRow.class
                        .getDeclaredField("userName")
                        .getAnnotation(CsvField.class)
                        .max())
                .isEqualTo(COLUMN_LENGTH);
    }

    private static Arguments request(String field, Function<String, Object> request) {
        return Arguments.of(field, request);
    }

    private static List<String> violations(Object request) {
        return VALIDATOR.validate(request).stream()
                .map(v -> v.getPropertyPath().toString())
                .toList();
    }
}
