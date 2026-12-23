package com.thinkfree.drive.download.token;

import com.thinkfree.drive.apikey.data.ApiKeyRef;
import com.thinkfree.drive.partition.PartitionKeyProvider;
import java.util.LinkedHashSet;

/**
 * 멀티 다운로드용 토큰 내부 Payload 구조
 *
 * @param apiKey 링크를 발급한 API Key. 로그인 사용자가 발급했으면 null
 */
public record MultiDownloadPayload(
        LinkedHashSet<DownloadItem> rl, Integer requestUserSeq, long expiresAt, ApiKeyRef apiKey) {

    public record DownloadItem(Integer ss, Long rs) implements PartitionKeyProvider {

        @Override
        public Integer getSharedByUserSeq() {
            return ss;
        }

        @Override
        public Long getResourceSeq() {
            return rs;
        }
    }
}
