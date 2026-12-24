package com.stowbase.identity.user.service;

import com.stowbase.identity.user.admin.dto.AdminUserSaveDto;
import com.stowbase.identity.user.admin.dto.AdminUserUpdateDto;
import com.stowbase.identity.user.data.LoginAttempt;
import com.stowbase.identity.user.data.UserAuthData;
import com.stowbase.identity.user.data.UserDetailWithRolesData;
import com.stowbase.identity.user.dto.ProfileImageResult;
import com.stowbase.identity.user.dto.UserSaveResult;
import com.stowbase.identity.user.dto.UserUpdateDto;
import com.stowbase.identity.user.entity.User;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import org.springframework.web.multipart.MultipartFile;

public interface UserService {

    UserSaveResult registerUser(AdminUserSaveDto saveDto, MultipartFile profileImageFile);

    /** 테넌트 생성 시 관리자 계정 — 보호 계정(is_protected='Y')으로 등록. 그 외는 registerUser 와 같다 */
    UserSaveResult registerTenantAdmin(AdminUserSaveDto saveDto);

    /** 내 정보 — 계정 값 + 보유 역할 전부(1회 조회), ACTIVE 아니면 USER_NOT_FOUND */
    UserDetailWithRolesData getCurrentUser(Integer userSeq);

    /** 같은 테넌트에 userId 를 쓰는 삭제되지 않은 계정이 있으면 DUPLICATE_EMAIL(userId 는 테넌트 안에서만 유일) */
    void exists(int tenantSeq, String userId);

    /** 행 잠금 — 관리 엔티티를 그대로 반환(예외): 호출부가 같은 트랜잭션에서 그 인스턴스로 판정·변경 감지 수정을 한다 */
    User lockUserBySeq(Integer userSeq);

    /** 행 잠금(관리 엔티티 목록) — 그 행들의 첫 로드에서. 관리 엔티티 반환(예외)은 {@link #lockUserBySeq} 와 같은 이유 */
    List<User> lockUsersBySeqList(List<Integer> userSeqList);

    /**
     * 여러 사용자 행을 user_seq 오름차순으로 하나씩 잠근다(중복·null 제외, 없는 사용자는 건너뜀 — 존재 판정은 호출부의 원래 흐름에 맡긴다).
     * 사용자 → 리소스 잠금 순서를 지키려고 리소스를 건드리기 전에 부른다 — 순서를 고정해 반대 방향 동시 요청끼리도 교착하지 않는다(10-14, 소유자가 바뀌는 이동).
     */
    void lockUsersInSeqOrder(Collection<Integer> userSeqs);

    void increaseUseQuotaByte(Long additionalBytes, int userSeq);

    void decreaseUseQuotaByte(Long additionalBytes, int userSeq);

    void updateUserByAdmin(Integer loginUserSeq, Integer userSeq, AdminUserUpdateDto updateDto);

    void updateCurrentUser(Integer loginUserSeq, UserUpdateDto updateDto);

    String uploadProfileImage(Integer userSeq, MultipartFile profileImage);

    ProfileImageResult downloadProfileImage(Integer userSeq);

    /**
     * 로그인 없이 여는 프로필 이미지 — 요청 주소의 테넌트({@code tenantSeq}, 주소로 정해지지 않으면 null)에 속한 사용자만 연다.
     * 다른 테넌트의 사용자는 없는 사용자와 같게 답해 번호로 존재를 알아낼 수 없게 한다. 테넌트에 속하지 않는 계정(슈퍼관리자)은 어느 주소에서나 연다.
     */
    ProfileImageResult downloadProfileImage(Integer tenantSeq, Integer userSeq);

    ProfileImageResult downloadAnonymousProfileImage(int animal, int color);

    void updatePassword(Integer userSeq, String userId, String encPwd, String newPwd);

    UserAuthData updatePasswordByAdmin(Integer userSeq, String encPwd);

    /** 틀린 비밀번호를 원자적으로 센다 — 새 트랜잭션(로그인이 실패로 롤백돼도 남는다) */
    LoginAttempt countLoginFailure(Integer userSeq);

    /** 비밀번호가 맞은 즉시 실패 횟수 초기화 — 새 트랜잭션(MFA 등 뒤 단계가 실패·롤백돼도 맞힌 시도가 잠금으로 쌓이지 않게) */
    void resetLoginFailureCountOnPasswordMatch(Integer userSeq);

    void resetLoginFailureCount(Integer userSeq);

    void recordLogin(Integer userSeq);

    void activateUser(Integer loginUserSeq, Integer userSeq, int tenantSeq, boolean isSeat, int constrainValue);

    void deactivateUser(Integer loginUserSeq, Integer userSeq);

    void withdraw(int userSeq, Instant pendingDeleteDate, Instant deleteScheduleTime);

    void setupMfaTotp(int userSeq, String mfaSecretKey);

    void confirmMfaTotp(int userSeq, Instant mfaConfirmData, Instant cutoffAt);

    int clearPendingMfaTotp(Instant cutoffAt, int updateUserSeq);

    void cancelMfa(int userSeq, int tenantSeq);

    /** 로그인 화면 요청 — 현재 테넌트(TenantContext)에서 userId 로 찾는다 */
    void sendPasswordResetLink(String userId, HttpServletRequest httpRequest);

    /** 설정 화면 요청 — 로그인한 본인(userSeq) */
    void sendPasswordResetLink(int userSeq, HttpServletRequest httpRequest);

    void verifyPasswordResetToken(String token);

    void resetPasswordByToken(String token, String newPwd);
}
