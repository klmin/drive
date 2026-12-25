package com.stowbase.identity.auth.token.blacklist.store;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.stowbase.common.redis.StowbaseRedisProperty;
import com.stowbase.identity.auth.token.blacklist.query.BlacklistEntry;
import com.stowbase.identity.auth.token.blacklist.query.BlacklistFindQuery;
import com.stowbase.identity.auth.token.blacklist.repository.BlacklistTokenQueryRepository;
import com.stowbase.identity.auth.token.blacklist.service.impl.DefaultBlacklistTokenFindService;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * JWT 블랙리스트 Redis 사본 — 실제 Redis(Testcontainers) + DB 원본은 목.
 * 끝 기준(todo B): Redis 정지·재시작(데이터 유실)·SET 실패 각각에서 로그아웃 토큰이 거절됨.
 */
@DisplayName("JWT 블랙리스트 Redis 사본")
class RedisBlacklistStoreTest {

    static GenericContainer<?> redisServer;
    static LettuceConnectionFactory connectionFactory;
    static StringRedisTemplate redis;

    final StowbaseRedisProperty property = new StowbaseRedisProperty("bt:");
    final BlacklistTokenQueryRepository db = mock(BlacklistTokenQueryRepository.class);
    RedisBlacklistStore store;
    DefaultBlacklistTokenFindService findService;

    static final Instant IN_ONE_HOUR = Instant.now().plus(Duration.ofHours(1));

    @BeforeAll
    static void startRedis() {
        redisServer = new GenericContainer<>(DockerImageName.parse("redis:7.4-alpine")).withExposedPorts(6379);
        redisServer.start();
        connectionFactory = new LettuceConnectionFactory(redisServer.getHost(), redisServer.getMappedPort(6379));
        connectionFactory.afterPropertiesSet();
        connectionFactory.start();
        redis = new StringRedisTemplate(connectionFactory);
    }

    @AfterAll
    static void stopRedis() {
        if (connectionFactory != null) {
            connectionFactory.destroy();
        }
        if (redisServer != null) {
            redisServer.stop();
        }
    }

    @BeforeEach
    void setUp() {
        redis.getConnectionFactory().getConnection().serverCommands().flushAll();
        store = new RedisBlacklistStore(redis, db, property, new SimpleMeterRegistry());
        findService = new DefaultBlacklistTokenFindService(db, store);
    }

    @AfterEach
    void clearSync() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
        store.shutdown();
    }

    private boolean isBlacklisted(String hash) {
        return findService.existsByTokenHash(new BlacklistFindQuery(hash));
    }

    private static boolean eventually(BooleanSupplier condition) throws InterruptedException {
        // 첫 재적재가 실패하면 다음 시도는 MIN_RELOAD_INTERVAL 뒤다
        long deadline = System.nanoTime()
                + RedisBlacklistStore.MIN_RELOAD_INTERVAL.plusSeconds(5).toNanos();
        while (System.nanoTime() < deadline) {
            if (condition.getAsBoolean()) {
                return true;
            }
            Thread.sleep(20);
        }
        return condition.getAsBoolean();
    }

    @Test
    @DisplayName("적재 뒤에는 Redis 로만 답한다 — DB 를 조회하지 않음, 블랙리스트 아님도 Redis 로")
    void answersFromRedisAfterLoad() {
        given(db.findAllNotExpired(any())).willReturn(List.of(new BlacklistEntry("h1", IN_ONE_HOUR)));
        assertThat(store.reload()).isEqualTo(1);

        assertThat(isBlacklisted("h1")).isTrue();
        assertThat(isBlacklisted("other")).isFalse();
        verify(db, never()).existsByTokenHash(any());
        assertThat(redis.getExpire("bt:bl:h1")).as("TTL = 토큰 남은 만료").isBetween(3500L, 3600L);
    }

    @Test
    @DisplayName("로그아웃 기록은 커밋 뒤에 사본에 들어간다, 롤백이면 안 들어간다")
    void addAfterCommit() {
        given(db.findAllNotExpired(any())).willReturn(List.of());
        store.reload();

        TransactionSynchronizationManager.initSynchronization();
        store.add("h2", IN_ONE_HOUR);
        assertThat(redis.hasKey("bt:bl:h2")).as("커밋 전").isFalse();
        TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
        assertThat(isBlacklisted("h2")).isTrue();

        TransactionSynchronizationManager.clearSynchronization();
        TransactionSynchronizationManager.initSynchronization();
        store.add("h3", IN_ONE_HOUR);
        TransactionSynchronizationManager.getSynchronizations()
                .forEach(s -> s.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));
        assertThat(redis.hasKey("bt:bl:h3")).as("롤백").isFalse();
    }

    @Test
    @DisplayName("Redis 재시작으로 데이터 유실 — 표시 키가 없으면 DB 로 확인해 거절하고, 뒤에서 다시 싣는다")
    void dataLossFallsBackToDbAndReloads() throws Exception {
        given(db.findAllNotExpired(any())).willReturn(List.of(new BlacklistEntry("h1", IN_ONE_HOUR)));
        store.reload();
        redis.getConnectionFactory().getConnection().serverCommands().flushAll(); // 재시작 + 데이터 유실

        when(db.existsByTokenHash(new BlacklistFindQuery("h1"))).thenReturn(true);
        assertThat(isBlacklisted("h1")).as("Redis 에 없지만 DB 로 거절").isTrue();
        verify(db).existsByTokenHash(new BlacklistFindQuery("h1"));

        assertThat(eventually(() -> Boolean.TRUE.equals(store.contains("h1"))))
                .as("뒤에서 재적재")
                .isTrue();
        assertThat(redis.hasKey("bt:bl-loaded")).isTrue();
    }

    /** opsForValue().set(k, v, ttl) 만 실패하고 나머지는 실제 Redis 로 가는 템플릿 */
    private static StringRedisTemplate failingTokenSet() {
        StringRedisTemplate spy = org.mockito.Mockito.spy(redis);
        ValueOperations<String, String> real = redis.opsForValue();
        @SuppressWarnings("unchecked")
        ValueOperations<String, String> ops =
                mock(ValueOperations.class, org.mockito.AdditionalAnswers.delegatesTo(real));
        org.mockito.Mockito.doThrow(new RedisConnectionFailureException("blip"))
                .when(ops)
                .set(anyString(), anyString(), any(Duration.class));
        org.mockito.Mockito.doReturn(ops).when(spy).opsForValue();
        return spy;
    }

    @Test
    @DisplayName("SET 실패 — 표시 키를 지워 DB 로 확인하게 한다(다른 토큰도 사본을 믿지 않음)")
    void writeFailureDropsLoadedMarker() {
        given(db.findAllNotExpired(any())).willReturn(List.of());
        store.reload();

        RedisBlacklistStore flaky = new RedisBlacklistStore(failingTokenSet(), db, property, new SimpleMeterRegistry());

        flaky.shutdown(); // 뒤에서 도는 재적재가 표시 키를 다시 두지 않게

        flaky.add("h4", IN_ONE_HOUR);
        assertThat(redis.hasKey("bt:bl-loaded")).as("표시 키 삭제").isFalse();

        when(db.existsByTokenHash(new BlacklistFindQuery("h4"))).thenReturn(true);
        assertThat(isBlacklisted("h4")).as("Redis 사본엔 없지만 DB 로 거절").isTrue();
    }

    @Test
    @DisplayName("재적재가 DB 를 읽은 뒤 다른 WAS 의 로그아웃 SET 이 실패하면 표시 키를 두지 않는다 — 다음 재적재에서 반영")
    void writeFailureDuringReloadKeepsDbFallback() throws InterruptedException {
        RedisBlacklistStore otherWas =
                new RedisBlacklistStore(failingTokenSet(), db, property, new SimpleMeterRegistry());
        otherWas.shutdown(); // 뒤에서 도는 재적재가 표시 키를 다시 두지 않게
        java.util.concurrent.atomic.AtomicBoolean firstRead = new java.util.concurrent.atomic.AtomicBoolean(true);
        given(db.findAllNotExpired(any())).willAnswer(inv -> {
            if (firstRead.getAndSet(false)) {
                otherWas.add("h7", IN_ONE_HOUR); // DB 목록을 읽은 직후 커밋된 로그아웃, Redis SET 실패
                return List.of();
            }
            return List.of(new BlacklistEntry("h7", IN_ONE_HOUR)); // 그 뒤 읽기엔 들어 있다
        });

        assertThat(store.reload()).as("세대가 바뀌어 완료 표시 안 함").isEqualTo(-1);
        assertThat(redis.hasKey("bt:bl-loaded")).isFalse();
        when(db.existsByTokenHash(new BlacklistFindQuery("h7"))).thenReturn(true);
        assertThat(isBlacklisted("h7")).as("DB 로 거절").isTrue();

        // 다음 재적재(contains() 가 뒤에서 띄운 것과 겹치면 -1 이라 끝날 때까지)
        assertThat(eventually(() -> store.reload() == 1 || Boolean.TRUE.equals(store.contains("h7"))))
                .as("다음 재적재")
                .isTrue();
        assertThat(store.contains("h7")).isTrue();
    }

    @Test
    @DisplayName("적재 도중 Redis 재시작(세대 키 유실) — 표시 키를 두지 않는다")
    void dataLossDuringReloadDoesNotMark() {
        given(db.findAllNotExpired(any())).willAnswer(inv -> {
            redis.getConnectionFactory().getConnection().serverCommands().flushAll();
            return List.of();
        });
        assertThat(store.reload()).isEqualTo(-1);
        assertThat(redis.hasKey("bt:bl-loaded")).isFalse();
    }

    @Test
    @DisplayName("메모리 부족(noeviction OOM) — SET 이 거절돼도 표시 키를 지워 DB 로 확인하고, OOM 동안 다시 표시하지 않는다")
    void outOfMemoryDropsLoadedMarker() {
        given(db.findAllNotExpired(any())).willReturn(List.of());
        store.reload();
        assertThat(redis.hasKey("bt:bl-loaded")).isTrue();

        var server = redis.getConnectionFactory().getConnection().serverCommands();
        server.setConfig("maxmemory-policy", "noeviction");
        server.setConfig("maxmemory", "1");
        try {
            store.add("h8", IN_ONE_HOUR); // SET → OOM
            assertThat(redis.hasKey("bt:bl-loaded")).as("DEL 은 OOM 에서도 허용").isFalse();

            when(db.existsByTokenHash(new BlacklistFindQuery("h8"))).thenReturn(true);
            assertThat(isBlacklisted("h8")).as("DB 로 거절").isTrue();
            assertThat(store.reload()).as("OOM 동안 표시 키를 두지 못함").isEqualTo(-1);
            assertThat(redis.hasKey("bt:bl-loaded")).isFalse();
        } finally {
            server.setConfig("maxmemory", "0");
        }
    }

    @Test
    @DisplayName("Redis 정지 — 조회 오류를 DB 로 넘겨 거절한다, 예외 없음")
    void redisDownFallsBackToDb() {
        LettuceConnectionFactory dead = new LettuceConnectionFactory("127.0.0.1", 1);
        dead.afterPropertiesSet();
        dead.start();
        try {
            RedisBlacklistStore down =
                    new RedisBlacklistStore(new StringRedisTemplate(dead), db, property, new SimpleMeterRegistry());
            DefaultBlacklistTokenFindService service = new DefaultBlacklistTokenFindService(db, down);
            when(db.existsByTokenHash(new BlacklistFindQuery("h5"))).thenReturn(true);

            assertThat(service.existsByTokenHash(new BlacklistFindQuery("h5"))).isTrue();
            down.add("h6", IN_ONE_HOUR); // 예외 없이 넘어간다
            assertThat(down.reload()).isEqualTo(-1);
            down.shutdown();
        } finally {
            dead.destroy();
        }
    }

    /** {@code down} 인 동안 모든 명령이 실패하는 템플릿 — 데이터는 실제 Redis 에 그대로 남는다(RDB 로 살아난 Redis 와 같은 상태) */
    private static StringRedisTemplate switchable(java.util.concurrent.atomic.AtomicBoolean down) {
        return mock(StringRedisTemplate.class, invocation -> {
            if (down.get()) {
                throw new RedisConnectionFailureException("down");
            }
            // getArguments 는 가변 인자를 펼쳐 그대로 다시 부를 수 없다
            return invocation
                    .getMethod()
                    .invoke(redis, ((org.mockito.invocation.Invocation) invocation).getRawArguments());
        });
    }

    @Test
    @DisplayName("Redis 가 멈춘 동안 로그아웃한 토큰 — 표시 키가 살아 있는 채 복구돼도 다시 실을 때까지 DB 로 거절한다")
    void logoutDuringOutageStaysRejectedAfterRecovery() throws InterruptedException {
        java.util.concurrent.atomic.AtomicBoolean down = new java.util.concurrent.atomic.AtomicBoolean();
        RedisBlacklistStore was = new RedisBlacklistStore(switchable(down), db, property, new SimpleMeterRegistry());
        try {
            given(db.findAllNotExpired(any())).willReturn(List.of());
            assertThat(was.reload()).isZero();
            assertThat(was.contains("h9")).isFalse();

            down.set(true);
            was.add("h9", IN_ONE_HOUR); // SET·DEL 모두 실패
            given(db.findAllNotExpired(any())).willReturn(List.of(new BlacklistEntry("h9", IN_ONE_HOUR)));
            down.set(false);

            assertThat(redis.hasKey("bt:bl-loaded")).as("표시 키가 살아남음").isTrue();
            assertThat(was.contains("h9")).as("복구 직후 false(통과)면 안 된다").isNotEqualTo(false);
            assertThat(eventually(() -> Boolean.TRUE.equals(was.contains("h9"))))
                    .as("요청이 스스로 띄운 재적재 뒤에는 사본으로 거절")
                    .isTrue();
        } finally {
            was.shutdown();
        }
    }

    @Test
    @DisplayName("오류를 본 뒤에는 Redis 에 다시 묻지 않고 DB 로 넘긴다 — 장애 동안 요청마다 timeout 을 기다리지 않게")
    void doesNotAskRedisWhileDistrusted() {
        java.util.concurrent.atomic.AtomicBoolean down = new java.util.concurrent.atomic.AtomicBoolean();
        StringRedisTemplate template = switchable(down);
        RedisBlacklistStore was = new RedisBlacklistStore(template, db, property, new SimpleMeterRegistry());
        try {
            given(db.findAllNotExpired(any())).willReturn(List.of());
            was.reload();
            down.set(true);
            assertThat(was.contains("a")).isNull(); // 오류를 처음 본 요청
            org.mockito.Mockito.verify(
                            template, org.mockito.Mockito.timeout(2000).atLeast(4))
                    .opsForValue();
            org.mockito.Mockito.clearInvocations(template); // 첫 재적재 시도까지 끝난 뒤, 다음 시도는 5초 뒤
            for (int i = 0; i < 20; i++) {
                assertThat(was.contains("a")).isNull();
            }
            verify(template, never()).opsForValue();
        } finally {
            was.shutdown();
        }
    }

    @Test
    @DisplayName("재적재 도중 이 WAS 의 로그아웃 기록이 실패하면 그 재적재로는 사본을 믿지 않는다")
    void failureDuringReloadKeepsDistrust() {
        java.util.concurrent.atomic.AtomicBoolean down = new java.util.concurrent.atomic.AtomicBoolean();
        RedisBlacklistStore was = new RedisBlacklistStore(switchable(down), db, property, new SimpleMeterRegistry());
        try {
            given(db.findAllNotExpired(any())).willAnswer(inv -> {
                down.set(true);
                was.add("h10", IN_ONE_HOUR); // DB 목록을 읽은 직후의 로그아웃 — 세대 키도 못 지운다
                down.set(false);
                return List.of();
            });
            assertThat(was.reload()).isZero();
            assertThat(redis.hasKey("bt:bl-loaded")).isTrue();
            assertThat(was.contains("h10")).isNull();
        } finally {
            was.shutdown();
        }
    }

    @Test
    @DisplayName("재적재가 Redis 오류로 실패하면 사본을 믿지 않고, DB 오류면 그대로 믿는다")
    void reloadFailureDistrustsOnlyOnRedisError() {
        java.util.concurrent.atomic.AtomicBoolean down = new java.util.concurrent.atomic.AtomicBoolean();
        RedisBlacklistStore was = new RedisBlacklistStore(switchable(down), db, property, new SimpleMeterRegistry());
        was.shutdown();
        given(db.findAllNotExpired(any())).willReturn(List.of());
        was.reload();

        given(db.findAllNotExpired(any())).willThrow(new IllegalStateException("db"));
        assertThat(was.reload()).isEqualTo(-1);
        assertThat(was.contains("a")).isFalse();

        down.set(true);
        assertThat(was.reload()).isEqualTo(-1);
        down.set(false);
        assertThat(was.contains("a")).isNull();
    }

    @Test
    @DisplayName("이미 만료된 토큰은 싣지 않는다")
    void expiredNotWritten() {
        given(db.findAllNotExpired(any())).willReturn(List.of());
        store.reload();
        store.add("old", Instant.now().minusSeconds(1));
        assertThat(redis.hasKey("bt:bl:old")).isFalse();
    }
}
