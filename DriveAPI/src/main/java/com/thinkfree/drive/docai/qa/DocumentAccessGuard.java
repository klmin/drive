package com.thinkfree.drive.docai.qa;

import com.thinkfree.drive.partition.PartitionKey;

import java.util.Collection;
import java.util.Set;

/** 검색 결과의 PG 권한 재확인 포트 — 색인 필터는 1차 거름이고, 돌려주기 전에 원본(PG)으로 다시 본다 */
public interface DocumentAccessGuard {

    /** keys 중 요청자가 지금 볼 수 있는 것(휴지통 제외) */
    Set<PartitionKey> viewable(int requestUserSeq, Collection<PartitionKey> keys);
}
