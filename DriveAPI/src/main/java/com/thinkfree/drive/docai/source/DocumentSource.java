package com.thinkfree.drive.docai.source;

import com.thinkfree.drive.resource.enums.ResourceType;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * 리소스의 현재 상태(PG) — 컨슈머는 이벤트 내용이 아니라 이것을 기준으로 처리한다.
 *
 * @param tenantSeq    소유자 테넌트(단일 테넌트 설치면 null)
 * @param storageKey   현재 내용의 스토리지 key(resource_save_name) — 내용 동일성 판단 기준
 * @param ancestorSeqs 상위 폴더 seq(루트 → 부모 순, 자기 자신 제외) — 질의 시점 권한 필터(상위 폴더 공유)용
 */
public record DocumentSource(
        int userSeq,
        long resourceSeq,
        Integer tenantSeq,
        ResourceType resourceType,
        String name,
        String ext,
        String contentType,
        long sizeByte,
        String storageKey,
        int versionNumber,
        boolean deleted,
        List<Long> ancestorSeqs,
        Instant updatedAt
) {

    public DocumentSource {
        ancestorSeqs = List.copyOf(ancestorSeqs);
    }

    public boolean isFile() {
        return resourceType == ResourceType.FILE;
    }

    /** 살아 있는(휴지통 아님) 파일 */
    public boolean isLiveFile() {
        return isFile() && !deleted;
    }

    /** 이 폴더 아래 문서들이 가질 상위 경로 = 내 상위 + 나 */
    public List<Long> pathIncludingSelf() {
        var path = new ArrayList<>(ancestorSeqs);
        path.add(resourceSeq);
        return path;
    }
}
