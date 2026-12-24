package com.stowbase.identity.adapter.in.web.user.usecase;

import com.stowbase.drive.upload.session.service.UploadSessionTxService;
import com.stowbase.identity.adapter.in.web.user.converter.UserResponseConverter;
import com.stowbase.identity.adapter.in.web.user.request.UserSearchRequest;
import com.stowbase.identity.adapter.in.web.user.response.UserQuotaResponse;
import com.stowbase.identity.adapter.in.web.user.response.UserResponse;
import com.stowbase.identity.adapter.in.web.user.response.UserSearchResponse;
import com.stowbase.identity.tenant.policy.TenantPolicy;
import com.stowbase.identity.user.enums.RoleType;
import com.stowbase.identity.user.enums.UserStatus;
import com.stowbase.identity.user.service.UserFindService;
import com.stowbase.identity.user.service.UserService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class UserUseCase {

    private final UserResponseConverter userResponseConverter;
    private final UserFindService userFindService;
    private final UserService userService;
    private final TenantPolicy tenantPolicy;
    private final UploadSessionTxService uploadSessionTxService;

    public List<UserSearchResponse> search(UserSearchRequest request, int requestUserSeq) {
        var users = userFindService.findOwnerCandidates(
                request.sk(), RoleType.USER, UserStatus.displayableStatuses(), requestUserSeq);
        return userResponseConverter.toUserSearchResponseList(users);
    }

    /** 내 정보 — 계정 값과 보유 역할 전부(enum 순서)를 한 번에 읽는다. roles 는 토큰의 로그인 역할과 별개 */
    public UserResponse getCurrentUser(Integer userSeq) {
        var user = userService.getCurrentUser(userSeq);
        return UserResponse.of(user, user.getRoles(), tenantPolicy.isSelfPasswordChangeable(userSeq));
    }

    /** 현재 사용량/전체 용량 — 없거나 ACTIVE 아니면 USER_NOT_FOUND(FindService) */
    public UserQuotaResponse getCurrentQuota(Integer userSeq) {
        var quota = userFindService.findUserQuotaByUserSeq(userSeq);
        return UserQuotaResponse.of(quota, uploadSessionTxService.sumUploadingByte(userSeq));
    }
}
