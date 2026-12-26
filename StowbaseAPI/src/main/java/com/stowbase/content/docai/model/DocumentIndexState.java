package com.stowbase.content.docai.model;

import java.util.List;
import java.util.Set;

/**
 * tb_document_index 한 행
 *
 * @param ocrPages 본문은 있지만 OCR 로 마저 읽을 쪽(1부터). 없으면 빈 목록
 */
public record DocumentIndexState(
        int userSeq,
        long resourceSeq,
        int versionNumber,
        String contentKey,
        DocumentIndexStatus status,
        int textLength,
        int chunkCount,
        boolean truncated,
        String embeddingModel,
        String failReason,
        int attempt,
        int textFormat,
        List<Integer> ocrPages) {

    /**
     * 본문 추출 형식 판 — 추출 방식이 바뀌면 올리고 {@link #outdatedText} 에 다시 추출할 형식을 적는다.
     * 2 = PDF 줄 끝 낱말을 다음 줄과 띄운다, 3 = 글꼴이 깨진 PDF 를 OCR 로 읽는다,
     * 4 = 글자가 그림·도형으로만 있는 쪽을 OCR 로 읽는다
     */
    public static final int TEXT_FORMAT = 4;

    /** 글꼴이 깨진 PDF 를 OCR 로 읽기 시작한 판 */
    private static final int OCR_BROKEN_FONT = 3;

    /** 낮은 판이면 다시 추출할 형식(소문자) */
    public static final String REFORMATTED_EXT = "pdf";

    /** 글자가 그림으로만 있는데 OCR 을 쓸 수 없었다 */
    public static final String EMPTY_TEXT = "EMPTY_TEXT";

    /** OCR 까지 했는데 글자가 없다 */
    public static final String OCR_EMPTY = "OCR_EMPTY";

    /** OCR 프로세스가 죽었다 — 파일 탓인지 서버 탓인지 모른다 */
    public static final String OCR_CRASHED = "OCR_CRASHED";

    /** 장애로 OCR 을 하루 넘게 하지 못했다 */
    public static final String OCR_GAVE_UP = "OCR_GAVE_UP";

    /** OCR 하려는데 스토리지에 원본이 없다 — 버킷 설정이 틀렸을 때도 이렇게 보여 백필로 되돌릴 수 있게 둔다 */
    public static final String OBJECT_MISSING = "OBJECT_MISSING";

    /** 이 사유로 실패했으면 (다시) OCR 해 볼 만하다. 형식을 지원하지 않던(UNSUPPORTED) 이미지도 그렇다 */
    public static final Set<String> WORTH_OCR = Set.of(EMPTY_TEXT, OCR_CRASHED, OCR_GAVE_UP, OBJECT_MISSING);

    /** 지금 내용(key)을 이미 처리했는지 — 결과가 성공이든 실패든 같은 내용이면 다시 하지 않는다 */
    public boolean processed(String currentKey) {
        return contentKey.equals(currentKey) && status != DocumentIndexStatus.PENDING;
    }

    /** 저장된 본문이 있는지 — 글꼴이 깨진 PDF 는 OCR 을 기다리는 동안에도 읽은 만큼 있다. 검색·요약은 끝난 본문(status.hasChunks)만 쓴다 */
    public boolean hasText() {
        return status.hasChunks() || status == DocumentIndexStatus.PENDING && chunkCount > 0;
    }

    /** 지금 내용(key)의 그림 속 글자를 읽을 차례를 기다리는지 — 일부 쪽만 기다리면 나머지 본문은 이미 쓴다. 같은 조건의 SQL: OcrQueue */
    public boolean awaitingOcr(String currentKey) {
        return contentKey.equals(currentKey) && (status == DocumentIndexStatus.PENDING || !ocrPages.isEmpty());
    }

    /** 글자를 얻지 못했지만 OCR 이면 얻을 수도 있다 — OCR 이 없던 때 처리한 파일을 백필로 다시 읽는 경로다. 본문(청크)이 있는 상태는 넣지 않는다: 다시 읽으려면 본문부터 지워야 한다. 같은 조건의 SQL: PiiQueryRepository */
    public boolean worthOcr() {
        return status == DocumentIndexStatus.UNSUPPORTED
                || status == DocumentIndexStatus.FAILED && failReason != null && WORTH_OCR.contains(failReason);
    }

    /** 글꼴이 깨진 PDF 라면 이미 OCR 을 거친 본문이다 */
    public boolean recognizedBrokenFont() {
        return textFormat >= OCR_BROKEN_FONT;
    }

    /** 본문은 있지만 옛 방식으로 추출했다 — 백필로 다시 추출한다. OCR 을 기다리는 본문도 판이 낮지만 곧 바뀐다. 같은 조건의 SQL: PiiQueryRepository */
    public boolean outdatedText(String ext) {
        return status.hasChunks() && ocrPages.isEmpty() && textFormat < TEXT_FORMAT && REFORMATTED_EXT.equals(ext);
    }

    /**
     * 지금 내용(key)의 청크가 있다(EXTRACTED·INDEXED, 글꼴이 깨져 OCR 을 기다리는 PDF) — 추출은 끝났고 색인 여부는 색인기가 판단한다.
     * 색인 단계가 DLQ 로 빠진 문서(EXTRACTED)와 색인 형식이 바뀐 문서(INDEXED)를 백필로 다시 색인하는 경로다
     */
    public boolean hasChunksOf(String currentKey) {
        return contentKey.equals(currentKey) && hasText();
    }
}
