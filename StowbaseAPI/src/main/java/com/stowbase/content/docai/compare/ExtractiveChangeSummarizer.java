package com.stowbase.content.docai.compare;

import com.stowbase.content.docai.compare.TextChange.Segment;
import java.util.List;
import java.util.stream.Collectors;

/** 외부 호출 없이 앞쪽 변경 몇 개를 그대로 적는다. 품질을 기대하는 구현이 아니다 */
public class ExtractiveChangeSummarizer implements ChangeSummarizer {

    private static final int MAX_CHANGES = 5;

    @Override
    public Result summarize(String fileName, List<TextChange> changes) {
        String summary = changes.stream()
                .limit(MAX_CHANGES)
                .map(change -> "- "
                        + change.segments().stream()
                                .map(Segment::text)
                                .collect(Collectors.joining())
                                .strip()
                                .replaceAll("\\s+", " "))
                .collect(Collectors.joining("\n"));
        return new Result(summary, changes.size() > MAX_CHANGES);
    }
}
