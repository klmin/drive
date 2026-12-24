package com.stowbase.identity.adapter.in.web.user.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import com.stowbase.drive.upload.session.service.UploadSessionTxService;
import com.stowbase.identity.adapter.in.web.user.converter.UserResponseConverter;
import com.stowbase.identity.adapter.in.web.user.response.UserResponse;
import com.stowbase.identity.tenant.policy.TenantPolicy;
import com.stowbase.identity.user.data.UserDetailWithRolesData;
import com.stowbase.identity.user.data.UserQuotaData;
import com.stowbase.identity.user.enums.RoleType;
import com.stowbase.identity.user.service.UserFindService;
import com.stowbase.identity.user.service.UserService;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
@DisplayName("UserUseCase 단위 테스트")
class UserUseCaseTest {

    private static final int USER = 10;

    @Mock
    private UserResponseConverter userResponseConverter;

    @Mock
    private UserFindService userFindService;

    @Mock
    private UserService userService;

    @Mock
    private TenantPolicy tenantPolicy;

    @Mock
    private UploadSessionTxService uploadSessionTxService;

    @InjectMocks
    private UserUseCase userUseCase;

    @Nested
    @DisplayName("getCurrentUser() - 본인 비밀번호 변경 가능 여부")
    class GetCurrentUser {

        private void currentUser() {
            UserDetailWithRolesData user = mock(UserDetailWithRolesData.class);
            given(user.getUserSeq()).willReturn(USER);
            given(user.getRoles()).willReturn(List.of(RoleType.USER, RoleType.ADMIN));
            given(userService.getCurrentUser(USER)).willReturn(user);
        }

        @Test
        @DisplayName("변경 가능(일반 계정·SELF_MANAGED 보호 계정) → isSelfPasswordChangeable=true")
        void changeable_true() {
            currentUser();
            given(tenantPolicy.isSelfPasswordChangeable(USER)).willReturn(true);

            UserResponse response = userUseCase.getCurrentUser(USER);

            assertThat(response.getIsSelfPasswordChangeable()).isTrue();
            assertThat(response.getUserSeq()).isEqualTo(USER);
            assertThat(response.getRoles()).containsExactly(RoleType.USER, RoleType.ADMIN);
        }

        @Test
        @DisplayName("변경 불가(SYSTEM_MANAGED 보호 계정) → isSelfPasswordChangeable=false")
        void notChangeable_false() {
            currentUser();
            given(tenantPolicy.isSelfPasswordChangeable(USER)).willReturn(false);

            assertThat(userUseCase.getCurrentUser(USER).getIsSelfPasswordChangeable())
                    .isFalse();
        }
    }

    @Test
    @DisplayName("getCurrentQuota() - 확정 사용량과 진행 중 업로드 합계(uploadingByte)를 따로 돌려준다")
    void currentQuota_separatesUploading() {
        given(userFindService.findUserQuotaByUserSeq(USER)).willReturn(new UserQuotaData(1_000L, 300L));
        given(uploadSessionTxService.sumUploadingByte(USER)).willReturn(200L);

        var response = userUseCase.getCurrentQuota(USER);

        assertThat(response.totalQuotaByte()).isEqualTo(1_000L);
        assertThat(response.useQuotaByte()).isEqualTo(300L);
        assertThat(response.uploadingByte()).isEqualTo(200L);
        assertThat(response.hasUnread()).isFalse();
    }
}
