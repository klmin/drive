package com.stowbase.content.adapter.in.web.admin.pii;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.common.security.TenantContext;
import com.stowbase.content.adapter.in.web.admin.pii.usecase.AdminPiiUseCase;
import com.stowbase.content.pii.backfill.PiiBackfillService;
import com.stowbase.content.pii.config.PiiProperty;
import com.stowbase.content.pii.exception.PiiErrorCode;
import com.stowbase.content.pii.policy.PiiSharePolicy;
import com.stowbase.content.pii.policy.PiiTenantPolicy;
import com.stowbase.content.pii.query.PiiQueryRepository;
import com.stowbase.platform.systemconfig.audit.SettingAuditService;
import com.stowbase.platform.systemconfig.service.SystemConfigFindService;
import com.stowbase.platform.systemconfig.service.SystemConfigService;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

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

        var status = useCase().status();

        assertThat(status.scanEnabled()).isTrue();
        assertThat(status.sharePolicy()).isEqualTo(PiiSharePolicy.WARN);
        assertThat(status.lowThreshold()).isEqualTo(20);
        assertThat(status.files()).containsEntry("HIGH", 2L).containsEntry("UNSCANNED", 5L);
    }

    @Test
    void 설정을_저장한_뒤_캐시를_비우고_바뀐_값만_감사_로그로_남긴다() {
        useCase().update(false, PiiSharePolicy.BLOCK, ADMIN);

        var order = inOrder(systemConfigService, tenantPolicy);
        order.verify(systemConfigService).upsertPiiScanStatus(TENANT, false, ADMIN);
        order.verify(systemConfigService).upsertPiiSharePolicy(TENANT, PiiSharePolicy.BLOCK, ADMIN);
        order.verify(tenantPolicy).evict(TENANT);
        verify(settingAuditService).recordSwitchChangeIfNeeded("piiScan", true, false);
        verify(settingAuditService)
                .recordChoiceChangeIfNeeded("piiSharePolicy", PiiSharePolicy.WARN, PiiSharePolicy.BLOCK);
    }

    @Test
    void 백필은_테넌트가_켜져_있어야_한다() {
        when(settings.isPiiScanEnabled(TENANT)).thenReturn(false);
        assertThatThrownBy(() -> useCase().backfill())
                .isInstanceOfSatisfying(
                        ApiRuntimeException.class,
                        e -> assertThat(e.getCode()).isEqualTo(PiiErrorCode.TENANT_DISABLED));
        verify(backfillService, never()).enqueueTenantAsync(TENANT);

        when(settings.isPiiScanEnabled(TENANT)).thenReturn(true);
        useCase().backfill();
        verify(backfillService).enqueueTenantAsync(TENANT);
    }

    private AdminPiiUseCase useCase() {
        return new AdminPiiUseCase(
                new PiiProperty(20, 2),
                settings,
                systemConfigService,
                settingAuditService,
                tenantPolicy,
                queryRepository,
                backfillService);
    }
}
