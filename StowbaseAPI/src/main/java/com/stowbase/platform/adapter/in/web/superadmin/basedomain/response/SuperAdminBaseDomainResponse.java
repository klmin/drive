package com.stowbase.platform.adapter.in.web.superadmin.basedomain.response;

/**
 * @param baseDomain 호스트만(포트 없음) — 테넌트 도메인 조합 재료
 * @param scheme     입력한 스킴. 없으면 null(아웃바운드는 요청 스킴 → https)
 * @param port       입력한 포트. 없거나 스킴 기본 포트면 null
 * @param address    화면 표시·수정용 {@code [scheme://]host[:port]}
 * @param tenantAddress 테넌트 주소 모양 — {@value #SLUG} 자리에 테넌트 슬러그가 들어간다({@code https://{slug}.example.com}, PATH 모드는 {@code https://example.com/t/{slug}})
 */
public record SuperAdminBaseDomainResponse(
        Integer baseDomainSeq, String baseDomain, String scheme, Integer port, String address, String tenantAddress) {

    public static final String SLUG = "{slug}";
}
