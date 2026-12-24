package com.stowbase.content.docai.assistant.search;

import com.stowbase.drive.resource.enums.ResourceType;
import java.time.Instant;

/**
 * 검색 결과 한 줄 — tb_ai_turn.files 에 저장 시점 스냅숏으로 남는다(다시 열 때 권한을 다시 확인한다).
 *
 * @param ss               드라이브 소유자(파일 열기·권한 조회 키)
 * @param contentHighlight 본문이 맞은 부분(HTML 이스케이프 + &lt;em&gt;) — 없으면 null
 */
public record FileHit(
        int ss,
        long resourceSeq,
        String name,
        ResourceType resourceType,
        String ext,
        String ownerName,
        Long sizeByte,
        Instant updateDate,
        String contentHighlight) {}
