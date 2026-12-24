package com.stowbase.drive.adapter.in.web.admin.systemconfig.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;

import com.stowbase.common.security.TenantContext;
import com.stowbase.common.util.MaskingUtils;
import com.stowbase.drive.adapter.in.web.admin.systemconfig.converter.DriveSystemConfigResponseConverter;
import com.stowbase.drive.storage.enums.StorageType;
import com.stowbase.drive.storage.result.StorageDetailResult;
import com.stowbase.drive.storage.service.StorageService;
import com.stowbase.identity.tenant.policy.TenantFeature;
import com.stowbase.identity.tenant.policy.TenantPolicy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
@DisplayName("AdminDriveSystemConfigUseCase")
class AdminDriveSystemConfigUseCaseTest {

    private static final int TENANT = 1;

    @Mock
    private DriveSystemConfigResponseConverter responseConverter;

    @Mock
    private StorageService storageService;

    @Mock
    private TenantPolicy tenantPolicy;

    @InjectMocks
    private AdminDriveSystemConfigUseCase adminDriveSystemConfigUseCase;

    // UseCase 가 테넌트를 요청 컨텍스트(TenantContext)에서 읽는다 — 필터 대신 직접 넣는다
    @BeforeEach
    void setTenant() {
        TenantContext.set(TENANT);
    }

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @Nested
    @DisplayName("getStorageInfo() - 설치 단위 접속 정보 마스킹")
    class GetStorageInfo {

        private final StorageDetailResult stored = new StorageDetailResult(
                StorageType.CEPH,
                "OC8Q****",
                "********",
                "t-stowbase-demo",
                "us-east-1",
                "http://172.17.163.141:9000",
                true);

        private StorageDetailResult converted() {
            ArgumentCaptor<StorageDetailResult> captor = ArgumentCaptor.forClass(StorageDetailResult.class);
            then(responseConverter).should().toStorageResponse(captor.capture());
            return captor.getValue();
        }

        @Test
        @DisplayName("조회 허용(SELF_MANAGED) → 저장소 서비스 값 그대로")
        void allowed_asIs() {
            given(storageService.getStorageInfo()).willReturn(stored);
            given(tenantPolicy.allows(TENANT, TenantFeature.STORAGE_INFO_VIEW)).willReturn(true);

            adminDriveSystemConfigUseCase.getStorageInfo();

            assertThat(converted()).isSameAs(stored);
        }

        @Test
        @DisplayName("조회 차단(SYSTEM_MANAGED) → accessKey·secretKey·버킷·리전·엔드포인트를 __MASKED__ 로, 나머지 그대로")
        void blocked_masked() {
            given(storageService.getStorageInfo()).willReturn(stored);
            given(tenantPolicy.allows(TENANT, TenantFeature.STORAGE_INFO_VIEW)).willReturn(false);

            adminDriveSystemConfigUseCase.getStorageInfo();

            StorageDetailResult result = converted();
            assertThat(result.accessKey()).isEqualTo(MaskingUtils.MASKED_PLACEHOLDER);
            assertThat(result.bucketName()).isEqualTo(MaskingUtils.MASKED_PLACEHOLDER);
            assertThat(result.endPoint()).isEqualTo(MaskingUtils.MASKED_PLACEHOLDER);
            assertThat(result.secretKey()).isEqualTo(MaskingUtils.MASKED_PLACEHOLDER);
            assertThat(result.storageType()).isEqualTo(StorageType.CEPH);
            assertThat(result.region()).isEqualTo(MaskingUtils.MASKED_PLACEHOLDER);
            assertThat(result.status()).isTrue();
        }
    }
}
