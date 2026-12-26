package com.stowbase.content.docai.compare;

import java.util.List;

/**
 * @param fromVersion 비교한 앞 버전의 번호
 * @param toVersion 비교한 뒤 버전의 번호 — 화면이 아는 현재 버전과 다를 수 있다
 * @param changes 본문에서 바뀐 곳. 엑셀이면 비어 있다
 * @param sheets  엑셀에서 바뀐 시트. 다른 형식이면 비어 있다
 * @param more 바뀐 곳이 많아 뒤쪽을 뺐는지
 */
public record VersionComparison(
        CompareStatus status,
        int fromVersion,
        int toVersion,
        List<TextChange> changes,
        List<SheetChange> sheets,
        boolean more) {

    static VersionComparison unavailable(CompareStatus status, int fromVersion, int toVersion) {
        return new VersionComparison(status, fromVersion, toVersion, List.of(), List.of(), false);
    }

    static VersionComparison of(TextComparer.Result result, int fromVersion, int toVersion) {
        return new VersionComparison(
                CompareStatus.COMPARED, fromVersion, toVersion, result.changes(), List.of(), result.more());
    }

    static VersionComparison of(SheetComparer.Result result, int fromVersion, int toVersion) {
        return new VersionComparison(
                CompareStatus.COMPARED, fromVersion, toVersion, List.of(), result.sheets(), result.more());
    }

    public boolean hasChanges() {
        return !changes.isEmpty() || !sheets.isEmpty();
    }

    /** 바뀐 곳을 글로 — 엑셀은 칸마다 주소를 붙인다 */
    List<TextChange> toText() {
        return sheets.isEmpty()
                ? changes
                : sheets.stream().flatMap(sheet -> sheet.toText().stream()).toList();
    }
}
