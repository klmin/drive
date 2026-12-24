package com.stowbase.content.docai.label;

/**
 * 분류를 보여 줘도 되는 범위 — 표시와 검색 필터가 같은 조건({@link DocumentLabelJooq#visible})을 쓴다.
 *
 * @param tenantSeq 이 테넌트 사용자의 드라이브에 있는 파일만
 * @param cleanOnly 악성코드 검사를 통과한 파일만(테넌트가 '검사 전 차단'을 켰을 때). 감염 파일은 언제나 빠진다
 */
public record DocumentLabelScope(int tenantSeq, boolean cleanOnly) {}
