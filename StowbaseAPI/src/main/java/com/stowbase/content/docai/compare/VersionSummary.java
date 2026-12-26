package com.stowbase.content.docai.compare;

/**
 * 두 버전 사이 바뀐 점의 요약.
 *
 * @param summary 비교하지 못했거나 바뀐 글이 없으면 null
 * @param partial 바뀐 곳이 많아 앞쪽만 요약했는지
 */
public record VersionSummary(CompareStatus status, int fromVersion, int toVersion, String summary, boolean partial) {}
