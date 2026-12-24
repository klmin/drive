package com.stowbase.content.pii.share;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.stowbase.audit.context.AuditLogContext;
import com.stowbase.audit.context.AuditLogContextHolder;
import com.stowbase.audit.enums.EventName;
import com.stowbase.audit.recorder.ImmediateAuditLogRecorder;
import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.common.objectmapper.util.ObjectMapperUtil;
import com.stowbase.content.pii.exception.PiiErrorCode;
import com.stowbase.content.pii.policy.PiiSharePolicy;
import com.stowbase.content.pii.policy.PiiTenantPolicy;
import com.stowbase.content.pii.share.PiiExposureRepository.HighRiskFile;
import com.stowbase.drive.resource.insight.PiiType;
import com.stowbase.drive.share.audit.ShareAuditLookupService;
import com.stowbase.drive.share.enums.ShareType;
import com.stowbase.identity.user.data.UserData;
import com.stowbase.identity.user.service.UserFindService;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PiiShareGuardTest {

    private static final int OWNER = 10;
    private static final int TENANT = 1;
    private static final long FILE = 100L;

    @Mock
    private PiiTenantPolicy tenantPolicy;

    @Mock
    private PiiExposureRepository repository;

    @Mock
    private UserFindService userFindService;

    @Mock
    private ShareAuditLookupService shareAuditLookupService;

    @Mock
    private ImmediateAuditLogRecorder immediateRecorder;

    @Mock
    private ObjectMapperUtil objectMapperUtil;

    private PiiShareGuard guard;

    @BeforeEach
    void setUp() {
        guard = new PiiShareGuard(
                tenantPolicy,
                repository,
                userFindService,
                shareAuditLookupService,
                immediateRecorder,
                objectMapperUtil);
        given(userFindService.findTenantSeqByUserSeq(OWNER)).willReturn(TENANT);
        given(tenantPolicy.isEnabled(TENANT)).willReturn(true);
        given(tenantPolicy.sharePolicy(TENANT)).willReturn(PiiSharePolicy.WARN);
        given(repository.findHighRisk(OWNER, FILE))
                .willReturn(List.of(new HighRiskFile(FILE, "명단.xlsx", Map.of(PiiType.RRN, 2))));
        given(objectMapperUtil.writeValueAsString(Mockito.any())).willReturn("{}");
    }

    @AfterEach
    void tearDown() {
        AuditLogContextHolder.clear();
    }

    @Test
    void 확인_없이_전체_공개하면_요약과_함께_PII_001() {
        var e = catchThrowableOfType(ApiRuntimeException.class, () -> guard.check(publicLink(null)));

        assertThat(e.getCode()).isEqualTo(PiiErrorCode.SHARE_CONFIRM_REQUIRED);
        assertThat(e.getDetails())
                .isEqualTo(
                        new PiiShareFinding(PiiShareScope.PUBLIC_LINK, 1, Map.of(PiiType.RRN, 2), List.of("명단.xlsx")));
        assertThat(AuditLogContextHolder.getAll()).isEmpty();
    }

    @Test
    void 확인하고_오면_허용하고_커밋과_함께_나갈_감사_로그를_쌓는다() {
        assertThatCode(() -> guard.check(publicLink(true))).doesNotThrowAnyException();

        assertThat(AuditLogContextHolder.getAll())
                .extracting(AuditLogContext::getEventName)
                .containsExactly(EventName.SHARE_PII_ACKNOWLEDGED);
        verifyNoInteractions(immediateRecorder);
    }

    @Test
    void 차단_정책은_확인해도_PII_002_이고_바로_감사_로그를_남긴다() {
        given(tenantPolicy.sharePolicy(TENANT)).willReturn(PiiSharePolicy.BLOCK);

        var e = catchThrowableOfType(ApiRuntimeException.class, () -> guard.check(publicLink(true)));

        assertThat(e.getCode()).isEqualTo(PiiErrorCode.SHARE_BLOCKED);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<AuditLogContext>> captor = ArgumentCaptor.forClass(List.class);
        verify(immediateRecorder).record(captor.capture());
        assertThat(captor.getValue()).singleElement().satisfies(c -> {
            assertThat(c.getEventName()).isEqualTo(EventName.SHARE_PII_BLOCKED);
            assertThat(c.getOutcomeStatus()).isEqualTo("FAILURE");
            assertThat(c.getTenantSeq()).isEqualTo(TENANT);
        });
    }

    @Test
    void 다른_테넌트_사용자를_새로_넣을_때도_묻는다() {
        var request = new PiiShareGuard.Request(
                OWNER,
                FILE,
                "명단.xlsx",
                ShareType.SPECIFIC_USERS,
                ShareType.SPECIFIC_USERS,
                List.of(user(20, TENANT), user(30, 2)),
                Set.of(20),
                null);

        var e = catchThrowableOfType(ApiRuntimeException.class, () -> guard.check(request));

        assertThat(((PiiShareFinding) e.getDetails()).scope()).isEqualTo(PiiShareScope.EXTERNAL_USERS);
    }

    @Test
    void 회사_안으로의_공유는_결과를_찾지도_않는다() {
        var request = new PiiShareGuard.Request(
                OWNER, FILE, "명단.xlsx", null, ShareType.ORG_LINK, List.of(user(20, TENANT)), Set.of(), null);

        assertThatCode(() -> guard.check(request)).doesNotThrowAnyException();
        verify(repository, never()).findHighRisk(anyInt(), anyLong());
    }

    @Test
    void 탐지가_꺼졌거나_정책이_OFF_거나_고위험이_없으면_통과() {
        given(tenantPolicy.isEnabled(TENANT)).willReturn(false);
        assertThatCode(() -> guard.check(publicLink(null))).doesNotThrowAnyException();

        given(tenantPolicy.isEnabled(TENANT)).willReturn(true);
        given(tenantPolicy.sharePolicy(TENANT)).willReturn(PiiSharePolicy.OFF);
        assertThatCode(() -> guard.check(publicLink(null))).doesNotThrowAnyException();

        given(tenantPolicy.sharePolicy(TENANT)).willReturn(PiiSharePolicy.BLOCK);
        given(repository.findHighRisk(OWNER, FILE)).willReturn(List.of()); // 검사 전·NONE·LOW
        assertThatCode(() -> guard.check(publicLink(null))).doesNotThrowAnyException();

        verifyNoInteractions(immediateRecorder);
    }

    private static PiiShareGuard.Request publicLink(Boolean acknowledged) {
        return new PiiShareGuard.Request(
                OWNER, FILE, "명단.xlsx", null, ShareType.PUBLIC_LINK, List.of(), Set.of(), acknowledged);
    }

    private static UserData user(int userSeq, int tenantSeq) {
        UserData u = Mockito.mock(UserData.class);
        given(u.getUserSeq()).willReturn(userSeq);
        given(u.getTenantSeq()).willReturn(tenantSeq);
        return u;
    }
}
