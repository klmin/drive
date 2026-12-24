package com.stowbase.identity.oauth2.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.stowbase.identity.oauth2.OAuth2UserPrincipal;
import java.security.Principal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.security.oauth2.server.authorization.OAuth2Authorization;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Boot 3.5(Jackson 2) 시절 oauth2_authorization 에 저장된 행을 Boot 4(Jackson 3) 매퍼가 그대로 읽는지.
 * 배포 직후에도 이미 발급된 인가 코드·refresh 토큰이 이어져야 한다 — 읽지 못하면 MCP 클라이언트가 전부 재로그인해야 한다.
 * 픽스처는 Boot 3.5 스택(SecurityJackson2Modules + OAuth2AuthorizationServerJackson2Module + OAuth2UserPrincipal 믹스인)이
 * attributes·access token metadata 컬럼에 실제로 쓴 JSON 그대로다.
 */
@DisplayName("인가 저장소 — Jackson 2 로 저장된 기존 행 호환")
class OAuth2AuthorizationJackson2CompatibilityTest {

    private static final String JACKSON2_ATTRIBUTES = """
            {"@class":"java.util.Collections$UnmodifiableMap","java.security.Principal":{"@class":"org.springframework.security.authentication.UsernamePasswordAuthenticationToken","authorities":["java.util.Collections$UnmodifiableRandomAccessList",[{"@class":"org.springframework.security.core.authority.SimpleGrantedAuthority","authority":"ROLE_USER"}]],"details":null,"authenticated":true,"principal":{"@class":"com.stowbase.identity.oauth2.OAuth2UserPrincipal","userSeq":10,"tenantSeq":1,"userId":"u@test.com","userName":"u","roles":["java.util.ArrayList",["ROLE_USER"]]},"credentials":null},"org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest":{"@class":"org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest","authorizationUri":"https://stowbase.example.com/oauth2/authorize","authorizationGrantType":{"value":"authorization_code"},"responseType":{"value":"code"},"clientId":"client-1","redirectUri":"https://client.example.com/callback","scopes":["java.util.Collections$UnmodifiableSet",["stowbase.read"]],"state":"state-1","additionalParameters":{"@class":"java.util.Collections$UnmodifiableMap","code_challenge":"abc","code_challenge_method":"S256"},"authorizationRequestUri":"https://stowbase.example.com/oauth2/authorize?response_type=code&client_id=client-1&scope=stowbase.read&state=state-1&redirect_uri=https://client.example.com/callback&code_challenge=abc&code_challenge_method=S256","attributes":{"@class":"java.util.Collections$UnmodifiableMap"}}}""";

    private static final String JACKSON2_ACCESS_TOKEN_METADATA = """
            {"@class":"java.util.Collections$UnmodifiableMap","metadata.token.claims":{"@class":"java.util.HashMap","sub":"u@test.com","aud":["java.util.ArrayList",["client-1","https://stowbase.example.com/mcp"]],"scope":["java.util.HashSet",["stowbase.read"]],"iss":"https://stowbase.example.com","exp":["java.time.Instant",1796086800.000000000],"iat":["java.time.Instant",1796083200.000000000],"client_id":"client-1","jti":"jti-1"},"metadata.token.invalidated":false}""";

    private final JsonMapper mapper = OAuth2AuthorizationServerConfig.authorizationJsonMapper();

    @Test
    @DisplayName("attributes — 로그인 Authentication(OAuth2UserPrincipal)과 인가 요청(PKCE)이 복원된다")
    void readsJackson2Attributes() {
        Map<String, Object> attributes = mapper.readValue(JACKSON2_ATTRIBUTES, new TypeReference<>() {});

        var authentication = (UsernamePasswordAuthenticationToken) attributes.get(Principal.class.getName());
        var principal = (OAuth2UserPrincipal) authentication.getPrincipal();
        assertThat(principal.getUserSeq()).isEqualTo(10);
        assertThat(principal.getTenantSeq()).isEqualTo(1);
        assertThat(principal.getRoles()).containsExactly("ROLE_USER");
        assertThat(authentication.getAuthorities())
                .extracting(GrantedAuthority::getAuthority)
                .containsExactly("ROLE_USER");

        var request = (OAuth2AuthorizationRequest) attributes.get(OAuth2AuthorizationRequest.class.getName());
        assertThat(request.getClientId()).isEqualTo("client-1");
        assertThat(request.getScopes()).containsExactly("stowbase.read");
        assertThat(request.getAdditionalParameters()).containsEntry("code_challenge", "abc");
    }

    @Test
    @DisplayName("access token metadata — 클레임(aud 목록·Instant)과 무효화 표시가 복원된다")
    void readsJackson2TokenMetadata() {
        Map<String, Object> metadata = mapper.readValue(JACKSON2_ACCESS_TOKEN_METADATA, new TypeReference<>() {});

        @SuppressWarnings("unchecked")
        var claims = (Map<String, Object>) metadata.get(OAuth2Authorization.Token.CLAIMS_METADATA_NAME);
        assertThat(claims.get("aud")).isEqualTo(List.of("client-1", "https://stowbase.example.com/mcp"));
        assertThat(claims.get("scope")).isEqualTo(Set.of("stowbase.read"));
        assertThat(claims.get("iat")).isEqualTo(Instant.parse("2026-12-01T00:00:00Z"));
        assertThat(metadata.get(OAuth2Authorization.Token.INVALIDATED_METADATA_NAME))
                .isEqualTo(false);
    }

    @Test
    @DisplayName("Jackson 3 로 다시 써도 같은 값으로 읽힌다 (배포 후 새로 저장되는 행)")
    void rewritesAndReadsBack() {
        Map<String, Object> attributes = mapper.readValue(JACKSON2_ATTRIBUTES, new TypeReference<>() {});
        Map<String, Object> reread = mapper.readValue(mapper.writeValueAsString(attributes), new TypeReference<>() {});

        var principal = (OAuth2UserPrincipal)
                ((UsernamePasswordAuthenticationToken) reread.get(Principal.class.getName())).getPrincipal();
        assertThat(principal.getRoles()).containsExactly("ROLE_USER");
    }
}
