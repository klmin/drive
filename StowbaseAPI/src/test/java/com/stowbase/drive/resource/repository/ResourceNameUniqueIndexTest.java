package com.stowbase.drive.resource.repository;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.stowbase.common.StowbaseFixtures;
import com.stowbase.common.StowbaseIntegrationTest;
import com.stowbase.identity.user.enums.RoleType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** uniq_resource_name — 앱의 이름 잠금을 거치지 않고 넣어도 같은 위치의 같은 이름을 DB 가 막는지 */
@StowbaseIntegrationTest
@Transactional
@DisplayName("리소스 이름 유니크 인덱스")
class ResourceNameUniqueIndexTest {

    @Autowired
    JdbcTemplate jdbc;

    StowbaseFixtures fixtures;
    int owner;
    long folder;

    @BeforeEach
    void setUp() {
        fixtures = StowbaseFixtures.of(jdbc);
        owner = fixtures.user(StowbaseFixtures.DEFAULT_TENANT, RoleType.USER, "소유자");
        folder = fixtures.folder(owner, null, "folder");
    }

    @Test
    @DisplayName("같은 폴더의 같은 이름은 막는다")
    void sameFolder_isRejected() {
        fixtures.file(owner, folder, "a.txt");

        assertThatThrownBy(() -> fixtures.file(owner, folder, "a.txt"))
                .isInstanceOf(DuplicateKeyException.class)
                .hasMessageContaining("resource_name");
    }

    @Test
    @DisplayName("루트(부모 NULL)의 같은 이름도 막는다")
    void root_isRejected() {
        fixtures.file(owner, null, "a.txt");

        assertThatThrownBy(() -> fixtures.file(owner, null, "a.txt")).isInstanceOf(DuplicateKeyException.class);
    }

    @Test
    @DisplayName("파일과 폴더, 다른 위치, 다른 소유자는 같은 이름을 쓸 수 있다")
    void differentScope_isAllowed() {
        int other = fixtures.user(StowbaseFixtures.DEFAULT_TENANT, RoleType.USER, "다른 소유자");
        fixtures.file(owner, folder, "same");

        assertThatCode(() -> {
                    fixtures.folder(owner, folder, "same");
                    fixtures.file(owner, null, "same");
                    fixtures.file(other, null, "same");
                })
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("휴지통에는 같은 이름이 여럿 있어도 되고, 그대로 되살리면 막는다")
    void trash_isExcludedUntilRestored() {
        long trashed = trashedFile("a.txt");
        trashedFile("a.txt");
        fixtures.file(owner, folder, "a.txt");

        assertThatThrownBy(() -> setDeleted(trashed, "N")).isInstanceOf(DuplicateKeyException.class);
    }

    long trashedFile(String name) {
        long seq = fixtures.file(owner, folder, name);
        setDeleted(seq, "Y");
        return seq;
    }

    void setDeleted(long seq, String deleted) {
        jdbc.update(
                "UPDATE tb_resource SET is_delete = ? WHERE user_seq = ? AND resource_seq = ?", deleted, owner, seq);
    }
}
