package com.thinkfree.drive.auditlog.store;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.thinkfree.drive.api.page.request.PagingRequest;
import com.thinkfree.drive.api.v1.admin.auditlog.enums.AuditEventType;
import com.thinkfree.drive.api.v1.admin.auditlog.request.AuditLogSearchRequest;
import com.thinkfree.drive.api.v1.admin.auditlog.response.AuditLogItemResponse;
import com.thinkfree.drive.api.v1.admin.auditlog.usecase.AuditLogQueryUseCase;
import com.thinkfree.drive.auditlog.aspect.annotation.AuditLog;
import com.thinkfree.drive.auditlog.config.AuditLogProperty;
import com.thinkfree.drive.auditlog.context.AuditLogContext;
import com.thinkfree.drive.auditlog.context.AuditLogContextHolder;
import com.thinkfree.drive.auditlog.enums.EventCategory;
import com.thinkfree.drive.auditlog.enums.EventName;
import com.thinkfree.drive.common.DriveIntegrationTest;
import com.thinkfree.drive.global.exception.ApiException;
import com.thinkfree.drive.global.security.TenantContext;
import com.zaxxer.hikari.HikariDataSource;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

/** 감사 로그의 DB 저장 — 업무 트랜잭션과의 관계, 테넌트별 조회, 내보내기, 보관 기간 */
@DriveIntegrationTest
@TestPropertySource(properties = "governance.audit.enabled=false")
@Import(AuditLogStoreIntegrationTest.Work.class)
class AuditLogStoreIntegrationTest {

    private static final int TENANT = 9101;
    private static final int OTHER_TENANT = 9102;

    @Autowired
    Work work;

    @Autowired
    AuditLogQueryUseCase query;

    @Autowired
    AuditLogRepository repository;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    DataSource dataSource;

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM tb_audit_log");
        jdbc.update("DELETE FROM tb_audit_log_test_work");
        TenantContext.set(TENANT);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
        AuditLogContextHolder.clear();
    }

    @Test
    void 변경_작업의_기록은_그_작업과_같은_트랜잭션에_들어간다() {
        work.rename("a.txt", "b.txt");

        assertThat(jdbc.queryForObject("""
                        SELECT count(DISTINCT xmin::text) = 1 AND count(*) = 2
                          FROM (SELECT xmin FROM tb_audit_log UNION ALL SELECT xmin FROM tb_audit_log_test_work) t
                        """, Boolean.class)).isTrue();
        assertThat(search().getFirst()).satisfies(log -> {
            assertThat(log.eventType()).isEqualTo("FILE_RENAME");
            assertThat(log.outcomeStatus()).isEqualTo("SUCCESS");
            assertThat(log.objectName()).isEqualTo("b.txt");
            assertThat(log.change()).isEqualTo(Map.of("before", "a.txt", "after", "b.txt"));
        });
    }

    @Test
    void 롤백된_작업은_성공_기록_없이_실패만_남긴다() {
        assertThatThrownBy(() -> work.failLogin()).isInstanceOf(IllegalStateException.class);

        await().pollInSameThread()
                .untilAsserted(() -> assertThat(search())
                        .singleElement()
                        .satisfies(log -> assertThat(List.of(log.eventType(), log.outcomeStatus()))
                                .containsExactly("LOGIN", "FAIL")));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM tb_audit_log_test_work", Integer.class))
                .isZero();
    }

    @Test
    void 바깥_트랜잭션이_롤백되면_성공_기록도_사라진다() {
        assertThatThrownBy(() -> work.failAfter(() -> work.rename("a.txt", "b.txt")))
                .isInstanceOf(IllegalStateException.class);

        assertThat(search()).isEmpty();
    }

    @Test
    void 트랜잭션이_없거나_읽기_전용이어도_남긴다() {
        work.download("a.txt");
        work.preview("a.txt");

        await().pollInSameThread()
                .untilAsserted(() -> assertThat(search())
                        .extracting(AuditLogItemResponse::eventType)
                        .containsExactly("FILE_PREVIEW", "FILE_DOWNLOAD"));
    }

    @Test
    void 트랜잭션이_연결을_모두_쥔_채_한꺼번에_실패해도_기다리지_않고_남긴다() throws Exception {
        int pool = dataSource.unwrap(HikariDataSource.class).getMaximumPoolSize();
        var allHolding = new CyclicBarrier(pool);
        try (var threads = Executors.newFixedThreadPool(pool)) {
            var works = IntStream.range(0, pool)
                    .mapToObj(i -> threads.submit(() -> work.failLogin(allHolding)))
                    .toList();
            for (var failed : works) {
                assertThatThrownBy(() -> failed.get(10, TimeUnit.SECONDS)).hasRootCauseMessage("fail");
            }
        }

        await().untilAsserted(() -> assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM tb_audit_log WHERE outcome_status = 'FAIL'", Integer.class))
                .isEqualTo(pool));
    }

    @Test
    void 테넌트가_없는_요청의_업무도_기록과_함께_끝난다() {
        TenantContext.clear();

        work.rename("a.txt", "b.txt");

        assertThat(jdbc.queryForMap("SELECT tenant_seq, tenant_name, event_type FROM tb_audit_log"))
                .containsEntry("tenant_seq", null)
                .containsEntry("tenant_name", null)
                .containsEntry("event_type", "FILE_RENAME");
        TenantContext.set(TENANT);
        assertThat(search()).isEmpty();
    }

    @Test
    void 짝이_없는_surrogate_가_섞여도_업무가_실패하지_않는다() {
        work.rename("a\uD83D.txt", "\uDE00b.txt");

        assertThat(search()).hasSize(1);
    }

    @Test
    void 테넌트마다_동시에_내보낼_수_있는_수가_정해져_있다() throws IOException {
        var running = IntStream.range(0, 3).mapToObj(i -> query.export(all())).toList();
        assertThatThrownBy(() -> query.export(all())).isInstanceOf(ApiException.class);
        TenantContext.set(OTHER_TENANT);
        query.export(all()).body().writeTo(OutputStream.nullOutputStream());

        for (var export : running) {
            export.body().writeTo(OutputStream.nullOutputStream());
        }

        TenantContext.set(TENANT);
        assertThat(export()).isNotEmpty();
    }

    @Test
    void 페이지_크기는_상한을_넘지_않는다() {
        jdbc.update("""
                INSERT INTO tb_audit_log (tenant_seq, occurred_date, event_type, outcome_status)
                SELECT ?, now(), 'FILE_OPEN', 'SUCCESS' FROM generate_series(1, 201)
                """, TENANT);

        assertThat(query.search(all(), new PagingRequest(1, Integer.MAX_VALUE)).getList())
                .hasSize(200);
        assertThat(query.search(all(), new PagingRequest(2, Integer.MAX_VALUE)).getList())
                .hasSize(1);
    }

    @Test
    void 이름에_섞인_NUL_때문에_업무가_실패하지_않는다() {
        String literal = "\\u0000";

        work.rename("a\0.txt", literal + "\0b.txt");

        assertThat(search().getFirst()).satisfies(log -> {
            assertThat(log.objectName()).isEqualTo(literal + "b.txt");
            assertThat(log.change()).isEqualTo(Map.of("before", "a.txt", "after", literal + "b.txt"));
        });
    }

    @Test
    void 다른_테넌트의_기록은_목록에도_내보내기에도_나오지_않는다() throws IOException {
        TenantContext.set(OTHER_TENANT);
        work.download("other.txt");
        TenantContext.set(TENANT);
        work.download("mine.txt");

        assertThat(search()).extracting(AuditLogItemResponse::objectName).containsExactly("mine.txt");
        assertThat(export()).contains("mine.txt").doesNotContain("other.txt");
    }

    @Test
    void 조건으로_거르고_최신순으로_나눈다() {
        work.download("1.txt");
        work.rename("1.txt", "2.txt");
        work.download("3.txt");
        var downloads = new AuditLogSearchRequest(
                null, null, null, EventCategory.FILE_FOLDER, List.of(AuditEventType.FILE_DOWNLOAD), null, "SUCCESS");

        var second = query.search(downloads, new PagingRequest(2, 1));

        assertThat(second.getList())
                .extracting(AuditLogItemResponse::objectName)
                .containsExactly("1.txt");
        assertThat(second.getPage().getTotalCount()).isEqualTo(2);
    }

    @Test
    void 내보내기는_묶음_경계에서_빠지거나_겹치지_않고_수식을_풀어_쓴다() throws IOException {
        jdbc.update("""
                INSERT INTO tb_audit_log (tenant_seq, occurred_date, event_type, outcome_status, object_name)
                SELECT ?, date_trunc('second', now()) - (i / 7) * interval '1 second', 'FILE_OPEN', 'SUCCESS', 'f' || i
                  FROM generate_series(1, 2000) i
                """, TENANT);
        work.download("=HYPERLINK(\"x\")");

        String csv = export();

        assertThat(csv.lines().filter(line -> line.contains("FILE_OPEN")).distinct())
                .hasSize(2000);
        assertThat(IntStream.of(1, 1000, 2000)).allMatch(i -> csv.contains("\"f" + i + "\""));
        assertThat(csv).contains("\"'=HYPERLINK(\"\"x\"\")\"");
    }

    @Test
    void 보관_기간이_지난_기록만_지운다() {
        work.download("new.txt");
        jdbc.update(
                "INSERT INTO tb_audit_log (tenant_seq, occurred_date, event_type, outcome_status) VALUES (?, now() - interval '366 days', 'LOGOUT', 'SUCCESS')",
                TENANT);

        new AuditLogCleanupScheduler(repository, new AuditLogProperty(Duration.ofDays(365))).deleteExpired();

        assertThat(search()).extracting(AuditLogItemResponse::objectName).containsExactly("new.txt");
    }

    private List<AuditLogItemResponse> search() {
        return query.search(all(), new PagingRequest(1, 20)).getList();
    }

    private String export() throws IOException {
        var output = new ByteArrayOutputStream();
        query.export(all()).body().writeTo(output);
        return output.toString(StandardCharsets.UTF_8);
    }

    private static AuditLogSearchRequest all() {
        return new AuditLogSearchRequest(null, null, null, null, null, null, null);
    }

    /** 실제 유스케이스처럼 두 어노테이션을 함께 단 작업 */
    static class Work {

        private final JdbcTemplate jdbc;

        Work(JdbcTemplate jdbc) {
            this.jdbc = jdbc;
            jdbc.execute("CREATE TABLE IF NOT EXISTS tb_audit_log_test_work (name text)");
        }

        @Transactional
        @AuditLog
        public void rename(String before, String after) {
            jdbc.update("INSERT INTO tb_audit_log_test_work VALUES (?)", after.replace("\0", ""));
            record(EventName.FILE_RENAME, after, before, after);
        }

        @Transactional
        @AuditLog(exceptionEventName = EventName.LOGIN_FAILED)
        public void failLogin() {
            jdbc.update("INSERT INTO tb_audit_log_test_work VALUES ('x')");
            throw new IllegalStateException("fail");
        }

        @Transactional
        @AuditLog(exceptionEventName = EventName.LOGIN_FAILED)
        public Void failLogin(CyclicBarrier allHolding) throws Exception {
            jdbc.queryForObject("SELECT 1", Integer.class);
            allHolding.await(10, TimeUnit.SECONDS);
            throw new IllegalStateException("fail");
        }

        @Transactional
        public void failAfter(Runnable action) {
            action.run();
            throw new IllegalStateException("fail");
        }

        @AuditLog
        public void download(String name) {
            record(EventName.FILE_DOWNLOAD, name, null, null);
        }

        @Transactional(readOnly = true)
        @AuditLog
        public void preview(String name) {
            record(EventName.FILE_PREVIEW, name, null, null);
        }

        private static void record(EventName eventName, String name, String before, String after) {
            AuditLogContextHolder.add(AuditLogContext.builder()
                    .eventName(eventName)
                    .objectSeq(1L)
                    .objectName(name)
                    .beforeValue(before)
                    .afterValue(after)
                    .build());
        }
    }
}
