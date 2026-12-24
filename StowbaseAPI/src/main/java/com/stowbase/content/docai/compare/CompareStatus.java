package com.stowbase.content.docai.compare;

public enum CompareStatus {
    /** 비교했다 — 바뀐 곳이 없을 수도 있다 */
    COMPARED,
    /** 본문을 꺼낼 수 없는 형식 */
    UNSUPPORTED,
    /** 한 버전이라도 파일 크기나 글자 수가 상한을 넘었다. 앞부분만 비교하면 잘린 자리가 변경으로 보이므로 비교하지 않는다 */
    TOO_LARGE,
    /** 글자 정보가 없는 PDF(스캔본) */
    NO_TEXT,
    /** 암호·손상·시간 초과 */
    EXTRACTION_FAILED
}
