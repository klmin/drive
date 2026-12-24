package com.stowbase.content.docai.index;

import com.stowbase.content.docai.source.DocumentSource;
import java.time.Instant;
import java.util.List;

/**
 * 색인 문서의 파일 메타(FILE 문서와 모든 CHUNK 문서에 같이 들어간다 — 질의 시점 권한 필터용).
 *
 * @param contentRev 색인한 내용의 표식 — 같은 파일의 옛 내용 청크를 지우는 기준
 */
public record IndexedFile(
        Integer tenantSeq,
        int driveUserSeq,
        long resourceSeq,
        List<Long> ancestorSeqs,
        String name,
        String ext,
        String contentType,
        long size,
        Instant updatedAt,
        int versionNumber,
        String contentRev) {

    public static IndexedFile of(DocumentSource source, String contentRev) {
        return new IndexedFile(
                source.tenantSeq(),
                source.userSeq(),
                source.resourceSeq(),
                source.ancestorSeqs(),
                source.name(),
                source.ext(),
                source.contentType(),
                source.sizeByte(),
                source.updatedAt(),
                source.versionNumber(),
                contentRev);
    }
}
