package com.stowbase.drive.resource.insight;

import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** 전체 검색에 더하는 내용 조건 — 내용을 색인·분류하는 모듈이 구현한다 */
public interface ResourceContentSearch {

    /** 본문이 맞은, 요청자가 볼 수 있는 파일 → 하이라이트(없으면 null). 기능이 꺼져 있거나 검색어가 없으면 빈 맵 */
    Map<Long, String> matchContent(int requestUserSeq, String keyword);

    /** @return 분류를 쓸 수 없는 테넌트면 빈 값 — 조건을 빼지 말고 결과 없음으로 답한다 */
    Optional<LabelCondition> labelCondition(DocumentType type, Set<DocumentTag> tags);
}
