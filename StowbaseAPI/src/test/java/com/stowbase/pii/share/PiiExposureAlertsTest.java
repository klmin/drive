package com.thinkfree.drive.pii.share;

import com.thinkfree.drive.notification.dto.NotificationWithEventSaveDto;
import com.thinkfree.drive.notification.event.enums.ActionType;
import com.thinkfree.drive.notification.service.NotificationService;
import com.thinkfree.drive.pii.policy.PiiSharePolicy;
import com.thinkfree.drive.pii.policy.PiiTenantPolicy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PiiExposureAlertsTest {

    private static final int TENANT = 1;
    private static final int OWNER = 7;
    private static final long FILE = 100L;

    private final PiiExposureRepository repository = mock(PiiExposureRepository.class);
    private final PiiTenantPolicy tenantPolicy = mock(PiiTenantPolicy.class);
    private final NotificationService notificationService = mock(NotificationService.class);
    private final PiiExposureAlerts alerts = new PiiExposureAlerts(repository, tenantPolicy, notificationService);

    @BeforeEach
    void setUp() {
        when(tenantPolicy.sharePolicy(TENANT)).thenReturn(PiiSharePolicy.WARN);
    }

    @Test
    void 회사_밖으로_열린_공유_아래면_파일_주인에게만_알린다() {
        when(repository.findExposure(OWNER, FILE, TENANT)).thenReturn(EnumSet.of(PiiShareScope.PUBLIC_LINK));

        alerts.highFound(TENANT, OWNER, FILE, "명단.xlsx");

        var saved = ArgumentCaptor.forClass(NotificationWithEventSaveDto.class);
        verify(notificationService).saveNotificationWithEvent(saved.capture());
        assertThat(saved.getValue().getActionType()).isEqualTo(ActionType.PII_EXPOSED);
        assertThat(saved.getValue().getFileName()).isEqualTo("명단.xlsx");
        assertThat(saved.getValue().getResourceSeq()).isEqualTo(FILE);
        assertThat(saved.getValue().getTargetUserSeqList()).isEqualTo(List.of(OWNER));
        assertThat(saved.getValue().getTenantSeq()).isEqualTo(TENANT);
    }

    @Test
    void 노출이_없으면_알리지_않는다() {
        when(repository.findExposure(OWNER, FILE, TENANT)).thenReturn(Set.of());

        alerts.highFound(TENANT, OWNER, FILE, "명단.xlsx");

        verify(notificationService, never()).saveNotificationWithEvent(any());
    }

    @Test
    void 공유_정책이_OFF면_노출도_묻지_않는다() {
        when(tenantPolicy.sharePolicy(TENANT)).thenReturn(PiiSharePolicy.OFF);

        alerts.highFound(TENANT, OWNER, FILE, "명단.xlsx");

        verifyNoInteractions(repository, notificationService);
    }

    @Test
    void 알림이_실패해도_검사를_되돌리지_않게_삼킨다() {
        when(repository.findExposure(OWNER, FILE, TENANT)).thenThrow(new IllegalStateException("db down"));

        assertThatCode(() -> alerts.highFound(TENANT, OWNER, FILE, "명단.xlsx")).doesNotThrowAnyException();
    }
}
