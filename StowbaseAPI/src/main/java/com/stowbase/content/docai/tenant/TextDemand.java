package com.stowbase.content.docai.tenant;

/**
 * 문서 AI 말고도 추출 본문이 필요한 기능 — 민감정보 탐지 등. 한 곳이라도 원하면 그 테넌트 파일을 추출한다.
 * 추출 본문은 PG 에만 남고, 임베딩(외부 API)은 문서 AI 가 켜진 테넌트만 한다.
 */
public interface TextDemand {

    boolean wantsText(Integer tenantSeq);
}
