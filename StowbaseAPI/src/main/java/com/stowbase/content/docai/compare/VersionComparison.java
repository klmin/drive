package com.stowbase.content.docai.compare;

import java.util.List;

/**
 * @param fromVersion 비교한 앞 버전의 번호
 * @param toVersion 비교한 뒤 버전의 번호 — 화면이 아는 현재 버전과 다를 수 있다
 * @param more 바뀐 곳이 많아 뒤쪽을 뺐는지
 */
public record VersionComparison(
        CompareStatus status, int fromVersion, int toVersion, List<TextChange> changes, boolean more) {

    static VersionComparison unavailable(CompareStatus status, int fromVersion, int toVersion) {
        return new VersionComparison(status, fromVersion, toVersion, List.of(), false);
    }

    static VersionComparison of(TextComparer.Result result, int fromVersion, int toVersion) {
        return new VersionComparison(CompareStatus.COMPARED, fromVersion, toVersion, result.changes(), result.more());
    }
}
