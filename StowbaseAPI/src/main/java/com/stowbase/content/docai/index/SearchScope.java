package com.stowbase.content.docai.index;

import java.util.Set;

/**
 * 질의 시점 권한 필터(설계 §4-3) — 공유가 바뀌어도 재색인이 필요 없게 색인에는 소유자·상위 경로만 두고 여기서 거른다.
 * <pre>tenant_seq = T AND (drive_user_seq = me OR resource_seq ∈ S OR ancestor_seqs ∈ S) [AND (resource_seq ∈ W OR ancestor_seqs ∈ W)]</pre>
 * 색인 필터는 1차 거름이다. 결과는 반환 전에 PG 권한을 한 번 더 확인한다(색인 지연·공유 해제 대비).
 *
 * @param tenantSeq   요청자 테넌트 — null 이면 단일 테넌트 설치라 걸지 않는다
 * @param userSeq     요청자(자기 드라이브 소유자)
 * @param sharedRoots 요청자에게 보기 권한으로 공유된(만료 전) 리소스 — 폴더면 하위 전체
 * @param within      질문 범위(폴더면 하위 전체, 파일이면 그 파일) — 권한 필터를 좁히기만 한다. 비면 제한 없음(ai-assistant.md §1-1)
 */
public record SearchScope(Integer tenantSeq, int userSeq, Set<Long> sharedRoots, Set<Long> within) {

    public SearchScope {
        sharedRoots = Set.copyOf(sharedRoots);
        within = Set.copyOf(within);
    }

    public SearchScope(Integer tenantSeq, int userSeq, Set<Long> sharedRoots) {
        this(tenantSeq, userSeq, sharedRoots, Set.of());
    }

    public SearchScope narrowedTo(Set<Long> resourceSeqs) {
        return new SearchScope(tenantSeq, userSeq, sharedRoots, resourceSeqs);
    }
}
