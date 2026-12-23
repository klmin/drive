package com.thinkfree.drive.permission.service;

import com.thinkfree.drive.global.exception.GlobalErrorCode;
import com.thinkfree.drive.global.security.TenantContext;
import com.thinkfree.drive.user.service.UserFindService;
import com.thinkfree.drive.valid.DriveAssert;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 익명 요청의 테넌트 경계 — 익명 계정은 테넌트가 없어 {@code TenantBoundaryFilter} 가 통과시키므로, 항목 주인의 테넌트로 대신 본다.
 *
 * <p>대조하지 않으면 전체 공개 항목을 다른 테넌트 주소로 열어, 주인 테넌트가 아닌 그쪽의 접속 IP 정책으로 검사받을 수 있다.
 */
@Component
@RequiredArgsConstructor
public class AnonymousTenantGuard {

    private final UserFindService userFindService;

    /** 항목 주인이 모두 요청 주소의 테넌트인지 확인한다 */
    public void check(List<Integer> ownerSeqs) {
        boolean allInTenant = userFindService.findDetailsByUserSeqs(ownerSeqs).stream()
                .allMatch(owner -> Objects.equals(owner.getTenantSeq(), TenantContext.get()));
        DriveAssert.throwIfFalse(allInTenant, GlobalErrorCode.INVALID_USER);
    }
}
