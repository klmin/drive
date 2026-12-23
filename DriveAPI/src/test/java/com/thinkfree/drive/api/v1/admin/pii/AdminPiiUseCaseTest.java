package com.thinkfree.drive.api.v1.admin.pii;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.thinkfree.drive.api.v1.admin.pii.usecase.AdminPiiUseCase;
import com.thinkfree.drive.auditlog.service.SettingAuditService;
import com.thinkfree.drive.docai.config.DocumentAiProperty;
import com.thinkfree.drive.global.exception.ApiRuntimeException;
import com.thinkfree.drive.global.security.TenantContext;
import com.thinkfree.drive.pii.backfill.PiiBackfillService;
import com.thinkfree.drive.pii.config.PiiProperty;
import com.thinkfree.drive.pii.exception.PiiErrorCode;
import com.thinkfree.drive.pii.policy.PiiSharePolicy;
import com.thinkfree.drive.pii.policy.PiiTenantPolicy;
import com.thinkfree.drive.pii.query.PiiQueryRepository;
import com.thinkfree.drive.systemconfig.service.SystemConfigFindService;
import com.thinkfree.drive.systemconfig.service.SystemConfigService;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

class AdminPiiUseCaseTest {

    private static final int TENANT = 3;
    private static final int ADMIN = 7;

    private final SystemConfigFindService settings = mock(SystemConfigFindService.class);
    private final SystemConfigService systemConfigService = mock(SystemConfigService.class);
    private final SettingAuditService settingAuditService = mock(SettingAuditService.class);
    private final PiiTenantPolicy tenantPolicy = mock(PiiTenantPolicy.class);
    private final PiiQueryRepository queryRepository = mock(PiiQueryRepository.class);
    private final PiiBackfillService backfillService = mock(PiiBackfillService.class);

    @BeforeEach
    void setUp() {
        TenantContext.set(TENANT);
        when(settings.isPiiScanEnabled(TENANT)).thenReturn(true);
        when(settings.findPiiSharePolicy(TENANT)).thenReturn(PiiSharePolicy.WARN);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void 상태는_설정과_등급별_집계를_준다() {
        when(queryRepository.countByLevelOfTenant(TENANT)).thenReturn(Map.of("HIGH", 2L, "UNSCANNED", 5L));

        var status = useCase(true).status();

        assertThat(status.available()).isTrue();
        assertThat(status.scanEnabled()).isTrue();
        assertThat(status.sharePolicy()).isEqualTo(PiiSharePolicy.WARN);
        assertThat(status.lowThreshold()).isEqualTo(20);
        assertThat(status.files()).containsEntry("HIGH", 2L).containsEntry("UNSCANNED", 5L);
    }

    @Test
    void 서버가_문서_분석을_하지_않으면_집계를_묻지_않는다() {
        var status = useCase(false).status();

        assertThat(status.available()).isFalse();
        assertThat(status.files()).isEmpty();
        verifyNoInteractions(queryRepository);
    }

    @Test
    void 설정을_저장한_뒤_캐시를_비우고_바뀐_값만_감사_로그로_남긴다() {
        useCase(true).update(false, PiiSharePolicy.BLOCK, ADMIN);

        var order = inOrder(systemConfigService, tenantPolicy);
        order.verify(systemConfigService).upsertPiiScanStatus(TENANT, false, ADMIN);
        order.verify(systemConfigService).upsertPiiSharePolicy(TENANT, PiiSharePolicy.BLOCK, ADMIN);
        order.verify(tenantPolicy).evict(TENANT);
        verify(settingAuditService).recordSwitchChangeIfNeeded("piiScan", true, false);
        verify(settingAuditService)
                .recordChoiceChangeIfNeeded("piiSharePolicy", PiiSharePolicy.WARN, PiiSharePolicy.BLOCK);
    }

    @Test
    void 백필은_서버와_테넌트가_모두_켜져_있어야_한다() {
        assertThatThrownBy(() -> useCase(false).backfill())
                .isInstanceOfSatisfying(
                        ApiRuntimeException.class,
                        e -> assertThat(e.getCode()).isEqualTo(PiiErrorCode.SERVER_DISABLED));

        when(settings.isPiiScanEnabled(TENANT)).thenReturn(false);
        assertThatThrownBy(() -> useCase(true).backfill())
                .isInstanceOfSatisfying(
                        ApiRuntimeException.class,
                        e -> assertThat(e.getCode()).isEqualTo(PiiErrorCode.TENANT_DISABLED));
        verify(backfillService, never()).enqueueTenantAsync(TENANT);

        when(settings.isPiiScanEnabled(TENANT)).thenReturn(true);
        useCase(true).backfill();
        verify(backfillService).enqueueTenantAsync(TENANT);
    }

    /** 문서 분석이 꺼진 서버에는 백필 빈이 없다 */
    private AdminPiiUseCase useCase(boolean serverEnabled) {
        DocumentAiProperty documentAi = mock(DocumentAiProperty.class);
        when(documentAi.enabled()).thenReturn(serverEnabled);
        return new AdminPiiUseCase(
                documentAi,
                new PiiProperty(20, 2),
                settings,
                systemConfigService,
                settingAuditService,
                tenantPolicy,
                queryRepository,
                provider(serverEnabled ? backfillService : null));
    }

    @SuppressWarnings("unchecked")
    private static <T> ObjectProvider<T> provider(T bean) {
        ObjectProvider<T> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(bean);
        return provider;
    }
}
