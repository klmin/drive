package com.thinkfree.drive.pgmigration;

import static org.assertj.core.api.Assertions.assertThat;

import com.thinkfree.drive.common.DriveIntegrationTest;
import java.sql.SQLException;
import java.util.Map;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** V21 — 쌓여 있던 접속 기록(tb_user_log)을 감사 로그와 사용자 컬럼으로 옮긴다. 따로 만든 빈 DB 에서 V20 까지 올린 뒤 확인한다 */
@DriveIntegrationTest
class AccessLogMigrationTest {

    private static final String DATABASE = "access_log_migration";

    @Autowired
    DataSource dataSource;

    @Autowired
    JdbcTemplate shared;

    private DataSource target;
    private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() throws SQLException {
        shared.execute("DROP DATABASE IF EXISTS " + DATABASE);
        shared.execute("CREATE DATABASE " + DATABASE);
        try (var connection = dataSource.getConnection()) {
            String url = connection.getMetaData().getURL().replaceFirst("(//[^/]+/)[^?]+", "$1" + DATABASE);
            target = new DriverManagerDataSource(url, "test", "test");
        }
        jdbc = new JdbcTemplate(target);
        migrateTo("20");
        jdbc.update("DELETE FROM tb_user_log");
    }

    @AfterEach
    void tearDown() {
        shared.execute("DROP DATABASE IF EXISTS " + DATABASE);
    }

    @Test
    void 사용자_컬럼과_감사_로그로_나눠_옮긴다() {
        userLog(2, "LOGIN", "USER", "2026-01-01");
        userLog(2, "LOGIN", "USER", "2026-01-03");
        userLog(2, "CHANGE_PASSWORD", "ADMIN", "2026-01-02");
        userLog(3, "LOGOUT", "USER", "2026-01-04");

        migrateTo("21");

        assertThat(jdbc.queryForList("""
                        SELECT user_seq, last_login_date::date::text AS login, password_change_date::date::text AS password
                          FROM tb_user WHERE user_seq IN (2, 3) ORDER BY user_seq
                        """))
                .extracting(Map::toString)
                .containsExactly(
                        "{user_seq=2, login=2026-01-03, password=2026-01-02}",
                        "{user_seq=3, login=null, password=null}");
        assertThat(jdbc.queryForList("""
                        SELECT account_seq, event_type, actor_id, client_ip, tenant_seq = 1 AS tenant
                          FROM tb_audit_log ORDER BY audit_log_seq
                        """).stream().map(Map::values).map(Object::toString))
                .containsExactly(
                        "[2, LOGIN, 2, 10.0.0.1, true]",
                        "[2, ADMIN_PASSWORD_CHANGE, null, 10.0.0.1, true]",
                        "[2, LOGIN, 2, 10.0.0.1, true]",
                        // 테넌트가 없는 익명 계정
                        "[3, LOGOUT, 3, 10.0.0.1, null]");
        assertThat(jdbc.queryForObject("SELECT to_regclass('tb_user_log') IS NULL", Boolean.class))
                .isTrue();
    }

    @Test
    void 감사_로그에_같은_기록이_있으면_다시_옮기지_않고_주인만_채운다() {
        userLog(2, "LOGIN", "USER", "2026-01-01");
        // 감사 로그를 저장하기 직전의 로그인 — 짝이 없으니 옮겨야 한다
        userLog(2, "LOGIN", "USER", "2026-01-04 23:59:30");
        userLog(2, "LOGIN", "USER", "2026-01-05 00:00:01");
        // 시각은 같아도 다른 계정·다른 활동이면 짝이 아니다
        userLog(3, "LOGIN", "USER", "2026-01-05 00:00:01");
        userLog(2, "LOGOUT", "USER", "2026-01-05 00:00:01");
        userLog(3, "CHANGE_PASSWORD", "USER", "2026-01-05 00:00:01");
        auditLog("LOGIN", "SUCCESS", "2", null);
        auditLog("LOGIN", "FAIL", "2", null);
        auditLog("USER_PASSWORD_CHANGE", "SUCCESS", "2", "3");
        auditLog("FILE_DOWNLOAD", "SUCCESS", "2", "77");

        migrateTo("21");

        assertThat(jdbc.queryForList(
                        "SELECT account_seq || ':' || event_type || ':' || to_char(occurred_date, 'MM-DD HH24:MI:SS') FROM tb_audit_log WHERE account_seq IS NOT NULL ORDER BY audit_log_seq",
                        String.class))
                .containsExactly(
                        "2:LOGIN:01-05 00:00:00",
                        "3:USER_PASSWORD_CHANGE:01-05 00:00:00",
                        "2:LOGIN:01-01 00:00:00",
                        "2:LOGIN:01-04 23:59:30",
                        "3:LOGIN:01-05 00:00:01",
                        "2:LOGOUT:01-05 00:00:01");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM tb_audit_log", Integer.class))
                .isEqualTo(8);
    }

    private void migrateTo(String version) {
        Flyway.configure()
                .dataSource(target)
                .locations("classpath:db/migration")
                .placeholderReplacement(false)
                .target(version)
                .load()
                .migrate();
    }

    private void userLog(int userSeq, String activity, String actor, String date) {
        jdbc.update(
                "INSERT INTO tb_user_log (user_seq, region, ip_address, activity_type, actor_type, register_date) VALUES (?, 'KR', '10.0.0.1', ?, ?, ?::timestamptz)",
                userSeq,
                activity,
                actor,
                date);
    }

    private void auditLog(String eventType, String outcome, String actorId, String objectId) {
        jdbc.update(
                "INSERT INTO tb_audit_log (tenant_seq, occurred_date, event_type, outcome_status, actor_id, object_id) VALUES (1, '2026-01-05', ?, ?, ?, ?)",
                eventType,
                outcome,
                actorId,
                objectId);
    }
}
