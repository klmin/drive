package com.stowbase.pgmigration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.stowbase.common.StowbaseIntegrationTest;
import java.sql.SQLException;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** V27 — 이미 있는 이름 중복을 정리하고 유니크 인덱스를 만든다. 따로 만든 빈 DB 에서 V26 까지 올린 뒤 확인한다 */
@StowbaseIntegrationTest
class ResourceNameUniqueMigrationTest {

    private static final String DATABASE = "resource_name_unique_migration";
    private static final String SUFFIX = " \\(중복 \\d+-[0-9a-f]{8}\\)";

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
        migrateTo("26");
    }

    @AfterEach
    void tearDown() {
        shared.execute("DROP DATABASE IF EXISTS " + DATABASE);
    }

    @Test
    void 먼저_만든_파일만_이름을_지키고_나머지는_확장자를_둔_채_바꾼다() {
        long first = file(null, "x.txt", "txt");
        long second = file(null, "x.txt", "txt");
        long third = file(null, "x.txt", "txt");
        long noExtension = file(null, "README", null);
        long noExtensionCopy = file(null, "README", null);
        String longName = "가".repeat(251) + ".txt";
        file(null, longName, "txt");
        long longCopy = file(null, longName, "txt");
        long sameNameFolder = folder(null, "x.txt");

        migrateTo("27");

        assertThat(name(first)).isEqualTo("x.txt");
        assertThat(name(second)).matches("x" + SUFFIX + "\\.txt");
        assertThat(name(third)).matches("x" + SUFFIX + "\\.txt").isNotEqualTo(name(second));
        assertThat(name(noExtension)).isEqualTo("README");
        assertThat(name(noExtensionCopy)).matches("README" + SUFFIX);
        assertThat(name(longCopy)).hasSize(255).matches("가+" + SUFFIX + "\\.txt");
        assertThat(name(sameNameFolder)).isEqualTo("x.txt");
        assertThat(jdbc.queryForList(
                        "SELECT aggregate_seq FROM tb_outbox_event WHERE event_type = 'RENAMED'", Long.class))
                .containsExactly(second, third, noExtensionCopy, longCopy);
    }

    @Test
    void 상위와_하위_폴더가_모두_중복이면_하위_경로까지_새_이름으로_맞춘다() {
        long top = folder(null, "a");
        long topCopy = folder(null, "a");
        long child = folder(topCopy, "b");
        long childCopy = folder(topCopy, "b");
        long leaf = folder(childCopy, "c");

        migrateTo("27");

        assertThat(path(top)).isEqualTo("a/");
        assertThat(path(topCopy)).isEqualTo(name(topCopy) + "/").matches("a" + SUFFIX + "/");
        assertThat(path(child)).isEqualTo(name(topCopy) + "/b/");
        assertThat(path(childCopy)).isEqualTo(name(topCopy) + "/" + name(childCopy) + "/");
        assertThat(name(childCopy)).matches("b" + SUFFIX);
        assertThat(path(leaf)).isEqualTo(path(childCopy) + "c/");
    }

    @Test
    void 폴더와_함께_버려진_하위의_중복도_정리해_복원할_수_있다() {
        long trashed = folder(null, "f");
        long kept = file(trashed, "a.txt", "txt");
        long copy = file(trashed, "a.txt", "txt");
        jdbc.update("UPDATE tb_resource SET is_delete = 'Y' WHERE resource_seq = ?", trashed);
        jdbc.update(
                "UPDATE tb_resource SET is_delete = 'Y', delete_parent_folder_seq = ? WHERE parent_folder_seq = ?",
                trashed,
                trashed);
        // 따로 버린 항목은 복원할 때 번호를 다시 매기므로 그대로 둔다
        long alone = file(null, "a.txt", "txt");
        long aloneCopy = file(null, "a.txt", "txt");
        jdbc.update("UPDATE tb_resource SET is_delete = 'Y' WHERE resource_seq IN (?, ?)", alone, aloneCopy);

        migrateTo("27");

        assertThat(name(kept)).isEqualTo("a.txt");
        assertThat(name(copy)).matches("a" + SUFFIX + "\\.txt");
        assertThat(name(aloneCopy)).isEqualTo("a.txt");
        assertThatCode(() -> jdbc.update(
                        "UPDATE tb_resource SET is_delete = 'N', delete_parent_folder_seq = NULL WHERE delete_parent_folder_seq = ?",
                        trashed))
                .doesNotThrowAnyException();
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

    private long file(Long parent, String name, String ext) {
        return insert("FILE", parent, name, ext);
    }

    private long folder(Long parent, String name) {
        long seq = insert("FOLDER", parent, name, null);
        jdbc.update("""
                UPDATE tb_resource r
                   SET full_path = coalesce((SELECT p.full_path FROM tb_resource p WHERE p.resource_seq = r.parent_folder_seq), '') || r.resource_name || '/',
                       full_path_seq = coalesce((SELECT p.full_path_seq FROM tb_resource p WHERE p.resource_seq = r.parent_folder_seq), '') || r.resource_seq || '/'
                 WHERE r.resource_seq = ?
                """, seq);
        return seq;
    }

    private long insert(String type, Long parent, String name, String ext) {
        return jdbc.queryForObject("""
                INSERT INTO tb_resource (user_seq, resource_type, parent_folder_seq, resource_name, original_file_name, ext, register_user_seq)
                VALUES (2, ?, ?, ?, ?, ?, 2) RETURNING resource_seq
                """, Long.class, type, parent, name, name, ext);
    }

    private String name(long seq) {
        return jdbc.queryForObject("SELECT resource_name FROM tb_resource WHERE resource_seq = ?", String.class, seq);
    }

    private String path(long seq) {
        return jdbc.queryForObject("SELECT full_path FROM tb_resource WHERE resource_seq = ?", String.class, seq);
    }
}
