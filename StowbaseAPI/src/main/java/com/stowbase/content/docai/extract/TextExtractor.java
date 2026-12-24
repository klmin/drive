package com.stowbase.content.docai.extract;

import java.nio.file.Path;

/**
 * 본문 추출 포트 — 지금은 in-process Tika. OOM·시간 초과가 잦으면 구현만 Tika Server(HTTP)로 바꾼다(설계 §5 ④).
 * 입력은 로컬 임시 파일 — 스토리지 읽기 실패(재시도 대상)와 파일 자체 문제(실패 상태)를 가르고, 파서가 임의 접근(PDF·zip)을 쓰게 한다.
 */
public interface TextExtractor {

    /**
     * @param ext 소문자 확장자 — 평문 계열은 파서 없이 디코딩
     * @throws ExtractionException 파일 자체 문제(손상·암호화·시간 초과)
     */
    ExtractedText extract(Path file, String ext) throws ExtractionException;
}
