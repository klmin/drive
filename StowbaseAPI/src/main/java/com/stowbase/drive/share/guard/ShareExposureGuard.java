package com.stowbase.drive.share.guard;

import com.stowbase.drive.share.enums.ShareType;
import com.stowbase.identity.user.data.UserData;
import java.util.Collection;
import java.util.Set;

/** 공유를 저장하기 전의 내용 검사 — 내용을 검사하는 모듈이 구현한다. 확인이 필요하거나 막아야 하면 예외를 던진다 */
public interface ShareExposureGuard {

    /**
     * 공유 요청 — 저장 전에 아는 값만으로 만든다.
     *
     * @param before          지금 공유 유형 — 새 공유면 null
     * @param after           요청한 공유 유형
     * @param targets         요청한 대상 전체(검증을 거친 사용자)
     * @param existingTargets 지금 대상 — 이미 공유받은 사람은 새 노출이 아니다
     * @param acknowledged    확인이 필요하다는 답(PII_001)을 받고 사용자가 확인했다
     */
    record Request(
            int ownerUserSeq,
            long resourceSeq,
            String resourceName,
            ShareType before,
            ShareType after,
            Collection<UserData> targets,
            Set<Integer> existingTargets,
            Boolean acknowledged) {}

    void check(Request request);
}
