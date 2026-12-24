package com.stowbase.content.docai.assistant.search;

import com.stowbase.common.search.enums.SortOrder;
import com.stowbase.drive.resource.enums.FileType;
import com.stowbase.drive.resource.enums.ResourceSortField;
import com.stowbase.drive.resource.enums.ResourceType;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * 자연어 검색 조건 — 해석이 끝난 값(ai-assistant-nl-search.md §2). 화면에 칩으로 보여 주고, 칩을 지우면 이 조건으로 다시 검색한다.
 * tb_ai_turn.criteria 에 그대로 저장한다.
 *
 * @param ownerQuery 사용자가 말한 소유자(해석 전) — 칩 표시용. owners 가 비었는데 이 값이 있으면 일치하는 사용자가 없던 것(결과 0건)
 * @param owners     해석한 소유자(같은 테넌트, 동명이인이면 여럿) — 검색은 IN
 * @param period     기간을 어떻게 말했는지(칩 표시용) — 실제 조건은 from·to
 * @param from       수정일 시작(포함)
 * @param to         수정일 끝(포함)
 */
public record FileSearchCriteria(
        String keyword,
        FileType fileType,
        ResourceType resourceType,
        String ownerQuery,
        List<Owner> owners,
        Period period,
        LocalDate from,
        LocalDate to,
        ResourceSortField sortBy,
        SortOrder sortOrder) {

    public FileSearchCriteria {
        owners = owners == null ? List.of() : List.copyOf(owners);
    }

    /** 걸러 내는 조건이 하나도 없다(정렬만) — 전체 목록을 "결과" 로 보여 주지 않는다 */
    public boolean isEmpty() {
        return keyword == null
                && fileType == null
                && resourceType == null
                && ownerQuery == null
                && owners.isEmpty()
                && from == null;
    }

    /** 소유자를 말했지만 같은 테넌트에 그런 사용자가 없다 */
    public boolean ownerUnmatched() {
        return owners.isEmpty() && ownerQuery != null;
    }

    /** 한 줄 요약 — 칩 재검색 턴의 질문, 다음 턴 LLM 맥락에 쓴다(파일 이름은 넣지 않는다) */
    public String summary() {
        List<String> parts = new ArrayList<>();
        if (keyword != null) {
            parts.add(keyword);
        }
        if (fileType != null) {
            parts.add(fileType.name());
        }
        if (resourceType != null) {
            parts.add(resourceType.name());
        }
        if (!owners.isEmpty()) {
            parts.add(owners.getFirst().name() + (owners.size() > 1 ? " +" + (owners.size() - 1) : ""));
        } else if (ownerQuery != null) {
            parts.add(ownerQuery);
        }
        if (from != null) {
            parts.add(from.equals(to) ? from.toString() : from + "~" + to);
        }
        return parts.isEmpty() ? "*" : String.join(" · ", parts);
    }

    public record Owner(String userId, String name) {}
}
