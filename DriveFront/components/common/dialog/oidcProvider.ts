import type { Schemas } from '@/types/api';

/**
 * 로그인 설정의 OIDC IdP 목록 한 칸 — 서버 응답(`OidcConfigResponse`)이거나 AddIdpDialog 로 붙인 저장 전 IdP.
 * 저장 전 IdP 는 서버 번호가 없어 `ssoProviderSeq` 가 null 이고, 설정 저장 때 함께 보내 번호를 받는다.
 */
export type OidcProviderItem = Omit<Schemas['OidcConfigResponse'], 'ssoProviderSeq'> & {
    ssoProviderSeq: number | null;
};
