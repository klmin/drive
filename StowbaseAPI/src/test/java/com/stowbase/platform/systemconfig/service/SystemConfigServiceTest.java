package com.stowbase.platform.systemconfig.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.then;

import com.stowbase.platform.systemconfig.entity.SystemConfig;
import com.stowbase.platform.systemconfig.repository.SystemConfigRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** 화면에서 받은 값이 어떤 키와 값으로 저장되는지 확인한다 */
@ExtendWith(MockitoExtension.class)
class SystemConfigServiceTest {

    private static final int TENANT = 42;
    private static final int USER = 7;

    @Mock
    SystemConfigRepository systemConfigRepository;

    @Mock
    SystemConfigFindService systemConfigFindService;

    @InjectMocks
    SystemConfigService service;

    @Test
    void MFA_사용_여부를_저장한다() {
        service.upsertMfaStatus(TENANT, USER, true);
        assertStored("mfa_status", "true");
    }

    @Test
    void 접근_제한_사용_여부를_저장한다() {
        service.upsertAccessRestrictionStatus(TENANT, USER, false);
        assertStored("access_restriction_status", "false");
    }

    @Test
    void 인텔렉트_사용_여부를_저장한다() {
        service.upsertIntellect(TENANT, USER, true);
        assertStored("intellect_status", "true");
    }

    @Test
    void 파일_크기_제한을_저장한다() {
        service.upsertFileSizeLimit(TENANT, USER, 1024L);
        assertStored("max_file_upload_size", "1024");
    }

    @Test
    void 파일_크기_제한이_null이면_제한_없음으로_저장한다() {
        service.upsertFileSizeLimit(TENANT, USER, null);
        assertStored("max_file_upload_size", "-1");
    }

    private void assertStored(String key, String value) {
        var saved = ArgumentCaptor.forClass(SystemConfig.class);
        then(systemConfigRepository).should().upsert(saved.capture());
        assertThat(saved.getValue())
                .extracting(SystemConfig::getTenantSeq, SystemConfig::getSettingKey, SystemConfig::getValueText)
                .containsExactly(TENANT, key, value);
    }
}
