package com.stowbase.content.docai.assistant;

import com.stowbase.drive.partition.PartitionKey;

/**
 * 대화 범위의 리소스 하나 — 이름·폴더 여부는 만든 시점 스냅숏(화면 칩 표시용). 권한은 쓸 때마다 다시 본다.
 *
 * @param ss 리소스가 있는 드라이브 소유자
 */
public record ScopeItem(int ss, long resourceSeq, String name, boolean folder) {

    public PartitionKey key() {
        return new PartitionKey(ss, resourceSeq);
    }
}
