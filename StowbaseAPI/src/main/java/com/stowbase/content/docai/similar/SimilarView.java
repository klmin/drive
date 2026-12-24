package com.stowbase.content.docai.similar;

import com.stowbase.content.docai.index.SimilarFile;
import java.util.List;

/** 유사 문서 조회 결과 — files 는 READY 일 때만, 비슷한 순 */
public record SimilarView(SimilarStatus status, List<SimilarFile> files) {

    static SimilarView of(SimilarStatus status) {
        return new SimilarView(status, List.of());
    }
}
