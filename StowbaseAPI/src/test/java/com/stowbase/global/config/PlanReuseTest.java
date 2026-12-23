package com.thinkfree.drive.global.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.thinkfree.drive.common.RepositoryTest;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * application.yml 의 실행 계획 재사용 설정(plan_cache_mode, prepareThreshold)이 실제 연결에 적용되는지 확인한다.
 * 둘 중 하나가 빠져도 기동·기능은 멀쩡하고 성능만 되돌아가므로 DB 가 본 결과로 검사한다.
 */
@DisplayName("실행 계획 재사용 — 첫 실행부터 준비된 쿼리와 generic plan 을 쓴다")
class PlanReuseTest extends RepositoryTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void firstExecutionUsesGenericPlan() {
        jdbc.queryForList("select /* plan-reuse */ user_seq from tb_user where user_id = ?", "nobody");

        Map<String, Object> plans = jdbc.queryForMap(
                "select generic_plans, custom_plans from pg_prepared_statements where statement like 'select /* plan-reuse */%'");

        assertThat(plans).containsEntry("generic_plans", 1L).containsEntry("custom_plans", 0L);
    }
}
