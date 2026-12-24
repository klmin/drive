package com.stowbase.content.pii.share;

import com.stowbase.drive.share.enums.ShareType;
import com.stowbase.identity.user.data.UserData;
import java.util.Collection;
import java.util.Objects;
import java.util.Set;

/**
 * 이번 공유 요청이 새로 여는 회사 밖 노출. 회사 안(조직 링크·같은 테넌트 사용자)은 묻지 않는다 — 매번 확인 창을 띄우면 경고가 무시되는 습관만 남는다.
 */
public enum PiiShareScope {
    /** 링크를 가진 누구나(익명 포함) */
    PUBLIC_LINK,
    /** 다른 테넌트 사용자 */
    EXTERNAL_USERS;

    /**
     * @param before        지금 공유 유형 — 새 공유면 null
     * @param after         요청한 공유 유형
     * @param targets       요청한 대상 전체(검증을 거친 사용자)
     * @param existing      지금 대상 — 이미 공유받은 사람은 새 노출이 아니다
     * @return 새 노출이 없으면 null
     */
    public static PiiShareScope of(
            ShareType before,
            ShareType after,
            Collection<UserData> targets,
            Set<Integer> existing,
            Integer ownerTenantSeq) {
        if (after == ShareType.PUBLIC_LINK && before != ShareType.PUBLIC_LINK) {
            return PUBLIC_LINK;
        }
        boolean newExternal = targets.stream()
                .filter(u -> !existing.contains(u.getUserSeq()))
                .anyMatch(u -> !Objects.equals(u.getTenantSeq(), ownerTenantSeq));
        return newExternal ? EXTERNAL_USERS : null;
    }
}
