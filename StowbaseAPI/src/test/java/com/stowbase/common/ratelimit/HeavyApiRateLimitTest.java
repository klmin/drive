package com.stowbase.common.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.stowbase.common.security.TenantContext;
import com.stowbase.drive.adapter.in.web.resource.controller.ResourceController;
import com.stowbase.drive.adapter.in.web.resource.converter.ResourceRequestConverter;
import com.stowbase.drive.adapter.in.web.resource.converter.ResourceResponseConverter;
import com.stowbase.drive.adapter.in.web.resource.request.ResourceListRequest;
import com.stowbase.drive.application.folder.FolderDownloadUseCase;
import com.stowbase.drive.application.folder.converter.FolderCommandConverter;
import com.stowbase.drive.application.resource.ResourceDownloadUseCase;
import com.stowbase.drive.application.resource.ResourceUseCase;
import com.stowbase.drive.application.resource.converter.ResourceToZipEntryConverter;
import com.stowbase.drive.delivery.DeliveryGuard;
import com.stowbase.drive.download.service.DownloadTokenAccessGuard;
import com.stowbase.drive.download.service.DownloadTokenService;
import com.stowbase.drive.download.token.DownloadPayload;
import com.stowbase.drive.resource.audit.ResourceAuditService;
import com.stowbase.drive.resource.enums.ResourceSearchType;
import com.stowbase.drive.resource.service.ResourceFindService;
import com.stowbase.drive.storage.service.StorageService;
import com.stowbase.identity.security.CustomUserDetails;
import com.stowbase.identity.security.UserDetailDto;
import com.stowbase.identity.security.enums.AuthSource;
import com.stowbase.identity.user.enums.RoleType;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

@DisplayName("무거운 API 요청 수 제한 — 전체 검색·zip 다운로드·테넌트 합계")
class HeavyApiRateLimitTest {

    final SimpleMeterRegistry meters = new SimpleMeterRegistry();

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    private HeavyApiRateLimitGuard guard(long searchPerUser, long zipPerUser, long perTenant) {
        return guard(true, searchPerUser, zipPerUser, perTenant);
    }

    private HeavyApiRateLimitGuard guard(boolean enabled, long searchPerUser, long zipPerUser, long perTenant) {
        RateLimitProperty property =
                new RateLimitProperty(enabled, 10, 100, 30, 5, 3, 20, 600, 60, searchPerUser, zipPerUser, perTenant);
        return new HeavyApiRateLimitGuard(new LocalRateLimiter(), property, meters);
    }

    private static MockHttpServletRequest from(String ip) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr(ip);
        return request;
    }

    private static CustomUserDetails user(int userSeq, RoleType role) {
        return new CustomUserDetails(new UserDetailDto(
                userSeq, "u" + userSeq, "u" + userSeq, role.getAuthority(), AuthSource.INTERNAL, 1, null));
    }

    @Test
    @DisplayName("버전 비교 — 사용자 기준, 다른 사용자는 영향 없음")
    void versionComparePerUser() {
        HeavyApiRateLimitGuard guard = guard(60, 10, 3000);
        TenantContext.set(1);
        for (int i = 0; i < HeavyApiRateLimitGuard.VERSION_COMPARES; i++) {
            guard.checkVersionCompare(1);
        }
        assertThatThrownBy(() -> guard.checkVersionCompare(1)).isInstanceOf(RateLimitExceededException.class);
        assertThatNoException().isThrownBy(() -> guard.checkVersionCompare(2));
    }

    @Test
    @DisplayName("SMTP 테스트 발송 — 테넌트 기준, 다른 테넌트는 영향 없음")
    void smtpTestPerTenant() {
        HeavyApiRateLimitGuard guard = guard(60, 10, 3000);
        TenantContext.set(1);
        for (int i = 0; i < HeavyApiRateLimitGuard.SMTP_TESTS; i++) {
            guard.checkSmtpTest();
        }
        assertThatThrownBy(guard::checkSmtpTest).isInstanceOf(RateLimitExceededException.class);

        TenantContext.set(2);
        assertThatNoException().isThrownBy(guard::checkSmtpTest);
    }

    @Test
    @DisplayName("전체 검색 — 사용자 기준, 다른 IP 로 바꿔도 같은 한도, 다른 사용자는 영향 없음")
    void searchPerUser() {
        TenantContext.set(1);
        HeavyApiRateLimitGuard guard = guard(2, 10, 100);

        guard.checkSearch(7, from("10.0.0.1"));
        guard.checkSearch(7, from("10.0.0.2"));
        assertThatThrownBy(() -> guard.checkSearch(7, from("10.0.0.3")))
                .isInstanceOf(RateLimitExceededException.class)
                .extracting("rule")
                .isEqualTo("search-user");
        assertThatNoException().isThrownBy(() -> guard.checkSearch(8, from("10.0.0.1")));
        assertThat(meters.counter("stowbase.rate.limit.rejected", "rule", "search-user")
                        .count())
                .isEqualTo(1.0);
    }

    @Test
    @DisplayName("익명 세션 — 사용자 대신 IP(테넌트별)로 센다")
    void anonymousByIp() {
        TenantContext.set(1);
        HeavyApiRateLimitGuard guard = guard(2, 2, 100);

        guard.checkSearch(null, from("10.0.0.1"));
        guard.checkSearch(null, from("10.0.0.1"));
        assertThatThrownBy(() -> guard.checkSearch(null, from("10.0.0.1")))
                .isInstanceOf(RateLimitExceededException.class)
                .extracting("rule")
                .isEqualTo("search-ip");
        assertThatNoException().isThrownBy(() -> guard.checkSearch(null, from("10.0.0.2")));
        TenantContext.set(2);
        assertThatNoException().isThrownBy(() -> guard.checkSearch(null, from("10.0.0.1")));

        TenantContext.set(1);
        guard.checkZipDownloadLink(null, from("10.0.0.5"));
        guard.checkZipDownloadLink(null, from("10.0.0.5"));
        assertThatThrownBy(() -> guard.checkZipDownloadLink(null, from("10.0.0.5")))
                .isInstanceOf(RateLimitExceededException.class)
                .extracting("rule")
                .isEqualTo("zip-download-ip");
    }

    @Test
    @DisplayName("zip 링크 발급 — 사용자 기준, 검색과 사용자 버킷은 따로")
    void zipPerUser() {
        TenantContext.set(1);
        HeavyApiRateLimitGuard guard = guard(1, 2, 100);

        guard.checkSearch(7, from("10.0.0.1"));
        guard.checkZipDownloadLink(7, from("10.0.0.1"));
        guard.checkZipDownloadLink(7, from("10.0.0.1"));
        assertThatThrownBy(() -> guard.checkZipDownloadLink(7, from("10.0.0.1")))
                .isInstanceOf(RateLimitExceededException.class)
                .extracting("rule")
                .isEqualTo("zip-download-user");
    }

    @Test
    @DisplayName("테넌트 합계 — 검색과 zip 을 합쳐 세고, 다른 테넌트는 영향 없음")
    void perTenant() {
        TenantContext.set(1);
        HeavyApiRateLimitGuard guard = guard(100, 100, 3);

        guard.checkSearch(1, from("10.0.0.1"));
        guard.checkZipDownloadLink(2, from("10.0.0.2"));
        guard.checkSearch(3, from("10.0.0.3"));
        assertThatThrownBy(() -> guard.checkSearch(4, from("10.0.0.4")))
                .isInstanceOf(RateLimitExceededException.class)
                .extracting("rule")
                .isEqualTo("heavy-tenant");

        TenantContext.set(2);
        assertThatNoException().isThrownBy(() -> guard.checkSearch(5, from("10.0.0.5")));
    }

    @Test
    @DisplayName("사용자 한도를 넘긴 요청은 테넌트 토큰을 쓰지 않는다")
    void userRejectionDoesNotSpendTenant() {
        TenantContext.set(1);
        HeavyApiRateLimitGuard guard = guard(1, 100, 2);

        guard.checkSearch(7, from("10.0.0.1")); // 테넌트 1/2
        for (int i = 0; i < 5; i++) {
            assertThatThrownBy(() -> guard.checkSearch(7, from("10.0.0.1")))
                    .extracting("rule")
                    .isEqualTo("search-user");
        }
        assertThatNoException().isThrownBy(() -> guard.checkSearch(8, from("10.0.0.2"))); // 테넌트 2/2
    }

    @Test
    @DisplayName("zip 토큰 — 같은 토큰은 분당 3번까지, 키는 토큰 원문이 아니라 해시")
    void zipToken() {
        HeavyApiRateLimitGuard guard = guard(100, 100, 100);

        for (int i = 0; i < HeavyApiRateLimitGuard.ZIP_TOKEN_USES; i++) {
            guard.checkZipDownloadToken("token-a");
        }
        assertThatThrownBy(() -> guard.checkZipDownloadToken("token-a"))
                .isInstanceOf(RateLimitExceededException.class)
                .extracting("rule")
                .isEqualTo("zip-download-token");
        assertThatNoException().isThrownBy(() -> guard.checkZipDownloadToken("token-b"));
        assertThat(HeavyApiRateLimitGuard.sha256Prefix("token-a")).hasSize(32).doesNotContain("token");
    }

    @Test
    @DisplayName("끄면 세지 않는다")
    void disabled() {
        HeavyApiRateLimitGuard guard = guard(false, 1, 1, 1);
        for (int i = 0; i < 5; i++) {
            guard.checkSearch(7, from("10.0.0.1"));
            guard.checkZipDownloadLink(7, from("10.0.0.1"));
            guard.checkZipDownloadToken("t");
        }
    }

    @Test
    @DisplayName("목록 컨트롤러 — 전체 검색(st=ALL)만 세고, 내 드라이브 목록(MY)은 세지 않는다. 넘으면 UseCase 전에 거절")
    void listController() {
        TenantContext.set(1);
        ResourceUseCase useCase = mock(ResourceUseCase.class);
        given(useCase.search(any(), anyInt())).willThrow(new IllegalStateException("reached"));
        ResourceController controller = new ResourceController(
                useCase,
                mock(ResourceDownloadUseCase.class),
                mock(ResourceRequestConverter.class),
                mock(ResourceResponseConverter.class),
                guard(1, 10, 100));
        CustomUserDetails details = user(7, RoleType.USER);

        for (int i = 0; i < 3; i++) {
            assertThatThrownBy(() ->
                            controller.findAllPaginated(list(ResourceSearchType.MY), null, details, from("10.0.0.1")))
                    .hasMessage("reached");
        }
        assertThatThrownBy(() ->
                        controller.findAllPaginated(list(ResourceSearchType.ALL), null, details, from("10.0.0.1")))
                .hasMessage("reached");
        assertThatThrownBy(() ->
                        controller.findAllPaginated(list(ResourceSearchType.ALL), null, details, from("10.0.0.1")))
                .isInstanceOf(RateLimitExceededException.class);
        verify(useCase, times(4)).search(any(), anyInt());
    }

    @Test
    @DisplayName("폴더 zip 토큰 다운로드 — 같은 토큰 4번째는 폴더 조회 전에 거절")
    void folderZipTokenReuse() {
        DownloadTokenService tokenService = mock(DownloadTokenService.class);
        given(tokenService.validateAndParse("dt"))
                .willReturn(new DownloadPayload(10L, 7, null, 7, Long.MAX_VALUE, null));
        ResourceFindService findService = mock(ResourceFindService.class);
        given(findService.findResourceHierarchy(any())).willThrow(new IllegalStateException("reached"));
        FolderDownloadUseCase useCase = new FolderDownloadUseCase(
                mock(FolderCommandConverter.class),
                mock(ResourceToZipEntryConverter.class),
                findService,
                mock(StorageService.class),
                tokenService,
                mock(DownloadTokenAccessGuard.class),
                mock(ResourceAuditService.class),
                guard(100, 100, 100),
                mock(DeliveryGuard.class));

        for (int i = 0; i < HeavyApiRateLimitGuard.ZIP_TOKEN_USES; i++) {
            assertThatThrownBy(() -> useCase.downloadByToken("dt", "10.0.0.1")).hasMessage("reached");
        }
        assertThatThrownBy(() -> useCase.downloadByToken("dt", "10.0.0.1"))
                .isInstanceOf(RateLimitExceededException.class);
        verify(findService, times(3)).findResourceHierarchy(any());
    }

    private static ResourceListRequest list(ResourceSearchType st) {
        return new ResourceListRequest(null, "kw", null, null, st, null, null, null, null, null, null, null, null);
    }
}
