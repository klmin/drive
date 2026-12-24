package com.stowbase.identity.apikey.data;

import com.stowbase.identity.auth.utils.TokenHasher;

/**
 * 요청을 인증한 API Key 를 가리키는 값 — 키가 만든 링크처럼 요청이 끝난 뒤에도 남는 것이 "그 키가 아직 유효한지" 확인할 때 쓴다.
 *
 * <p>재발급은 행(seq)과 상태를 그대로 두고 키 문자열만 바꾸므로 seq 만으로는 예전 키를 구분하지 못한다. 키 원문 대신 해시를 싣는다.
 */
public record ApiKeyRef(int seq, String hash) {

    public static ApiKeyRef of(ApiKeyData apiKey) {
        return new ApiKeyRef(apiKey.getApiKeySeq(), TokenHasher.hash(apiKey.getApiKey()));
    }
}
