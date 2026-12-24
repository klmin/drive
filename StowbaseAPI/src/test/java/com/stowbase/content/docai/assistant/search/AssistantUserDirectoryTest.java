package com.stowbase.content.docai.assistant.search;

import static org.assertj.core.api.Assertions.assertThat;

import com.stowbase.common.RepositoryTest;
import com.stowbase.common.StowbaseFixtures;
import com.stowbase.content.docai.assistant.search.FileSearchCriteria.Owner;
import com.stowbase.identity.user.enums.RoleType;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class AssistantUserDirectoryTest extends RepositoryTest {

    @Autowired
    private AssistantUserDirectory directory;

    @Autowired
    private JdbcTemplate jdbc;

    private String kim;
    private String kim2;
    private String otherTenantKim;

    @BeforeEach
    void setUp() {
        var fixtures = StowbaseFixtures.of(jdbc);
        kim = userId(fixtures.user(StowbaseFixtures.DEFAULT_TENANT, RoleType.USER, "김철수"));
        kim2 = userId(fixtures.user(StowbaseFixtures.DEFAULT_TENANT, RoleType.USER, "김철수"));
        userId(fixtures.user(StowbaseFixtures.DEFAULT_TENANT, RoleType.USER, "김철수진"));
        int deleted = fixtures.user(StowbaseFixtures.DEFAULT_TENANT, RoleType.USER, "김철수");
        jdbc.update("UPDATE tb_user SET status = 'DELETED' WHERE user_seq = ?", deleted);
        Integer otherTenant = jdbc.queryForObject(
                "INSERT INTO tb_tenant (tenant_name, register_user_seq) VALUES ('다른 회사', 1) RETURNING tenant_seq",
                Integer.class);
        otherTenantKim = userId(fixtures.user(otherTenant, RoleType.USER, "김철수"));
    }

    @Test
    void 이름이_같은_사용자를_먼저_찾고_같은_테넌트의_표시_가능한_계정만_준다() {
        assertThat(directory.findByName(StowbaseFixtures.DEFAULT_TENANT, "김철수", 5))
                .extracting(Owner::userId)
                .containsExactlyInAnyOrder(kim, kim2);
        // 그대로 같은 이름이 없으면 이름에 들어 있는 사용자
        assertThat(directory.findByName(StowbaseFixtures.DEFAULT_TENANT, "철수진", 5))
                .extracting(Owner::name)
                .containsExactly("김철수진");
        assertThat(directory.findByName(StowbaseFixtures.DEFAULT_TENANT, "김철수", 1))
                .hasSize(1);
        // LIKE 와일드카드는 글자로
        assertThat(directory.findByName(StowbaseFixtures.DEFAULT_TENANT, "%", 5))
                .isEmpty();
    }

    @Test
    void ID_로_다시_확인할_때도_다른_테넌트_사용자는_나오지_않는다() {
        assertThat(directory.findByUserIds(StowbaseFixtures.DEFAULT_TENANT, List.of(kim, otherTenantKim)))
                .extracting(Owner::userId)
                .containsExactly(kim);
        assertThat(directory.findByUserIds(StowbaseFixtures.DEFAULT_TENANT, List.of()))
                .isEmpty();
    }

    private String userId(int userSeq) {
        return jdbc.queryForObject("SELECT user_id FROM tb_user WHERE user_seq = ?", String.class, userSeq);
    }
}
