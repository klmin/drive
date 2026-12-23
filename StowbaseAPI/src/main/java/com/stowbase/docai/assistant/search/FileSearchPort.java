package com.thinkfree.drive.docai.assistant.search;

import com.thinkfree.drive.partition.PartitionKey;

import java.util.Collection;
import java.util.List;

/**
 * 파일 찾기 — 구현은 기존 전체 검색(권한·필터·정렬·본문 매치가 검색창과 같다).
 * docai 가 application 계층을 직접 부르지 않게 포트로 둔다(전체 검색이 이미 docai 본문 검색을 쓴다).
 */
public interface FileSearchPort {

    /**
     * @param within 대화 범위(폴더는 하위 전체) — 비면 볼 수 있는 파일 전체
     * @param size   첫 페이지 크기
     */
    List<FileHit> search(int requestUserSeq, FileSearchCriteria criteria, Collection<PartitionKey> within, int size);
}
