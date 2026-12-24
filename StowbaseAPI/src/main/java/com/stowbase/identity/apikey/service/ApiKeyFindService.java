package com.stowbase.identity.apikey.service;

import com.stowbase.identity.apikey.data.ApiKeyData;
import com.stowbase.identity.apikey.data.ApiKeyRef;
import com.stowbase.identity.apikey.query.ApiKeyListQuery;
import java.util.List;

public interface ApiKeyFindService {

    /** 관리자 목록 — 자기 테넌트의 ADMIN·USER role 키 */
    List<ApiKeyData> findAll(ApiKeyListQuery query);
    /** 사용자 목록 — 본인이 발급한 키 */
    List<ApiKeyData> findAllByRegisterUser(ApiKeyListQuery query);
    /** 슈퍼관리자 목록 — 전체. tenantSeq 를 주면 그 테넌트로 좁힌다 */
    List<ApiKeyData> findAllForSuperAdmin(ApiKeyListQuery query);

    ApiKeyData findActiveByApiKey(String apiKey, Integer tenantSeq);
    /** 키가 아직 유효한지 — 비활성·만료·삭제됐거나 재발급으로 키 값이 바뀌었으면 false. 대상 계정의 상태·역할은 보지 않는다 */
    boolean isUsable(ApiKeyRef ref);
    /** 테넌트 경계 판정용(@TenantApiKey) — 키가 없거나 테넌트가 없는(슈퍼관리자) 키면 API_KEY_NOT_FOUND */
    Integer findTenantSeqByApiKeySeq(int apiKeySeq);
}
