package com.thinkfree.drive.download.service;

import com.thinkfree.drive.apikey.data.ApiKeyRef;
import com.thinkfree.drive.download.token.DownloadPayload;
import com.thinkfree.drive.download.token.MultiDownloadPayload;
import com.thinkfree.drive.download.token.VersionDownloadPayload;
import com.thinkfree.drive.global.exception.ApiRuntimeException;
import com.thinkfree.drive.resource.exception.ResourceErrorCode;
import com.thinkfree.drive.util.SecurityUtil;
import jakarta.annotation.PostConstruct;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashSet;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

@Service
@RequiredArgsConstructor
public class DownloadTokenService {

    @Value("${download.secret.key}")
    private String secretKey;

    @Value("${download.expire}")
    private Duration expire;

    /** 이어받기를 지원하는 파일·버전 링크의 수명 — 끊긴 뒤 같은 링크로 다시 요청하므로 다운로드가 끝날 만큼 길어야 한다 */
    @Value("${download.resumable-expire}")
    private Duration resumableExpire;

    private final ObjectMapper objectMapper;

    private Mac macTemplate; // thread-safe cloneable

    @PostConstruct
    void init() {
        try {
            macTemplate = Mac.getInstance("HmacSHA256");
            macTemplate.init(new SecretKeySpec(secretKey.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        } catch (Exception e) {
            throw new IllegalStateException("Failed to initialize HMAC engine", e);
        }
    }

    /** 파일 링크 — 이어받기 동안 살아 있다 */
    public String createSignedUrl(Long resourceSeq, Integer userSeq, Integer sharedByUserSeq, int requestUserSeq) {
        return createToken(new DownloadPayload(
                resourceSeq, userSeq, sharedByUserSeq, requestUserSeq, expiresAfter(resumableExpire), issuerApiKey()));
    }

    /** 폴더 zip 링크 */
    public String createSignedUrlForFolder(
            Long resourceSeq, Integer userSeq, Integer sharedByUserSeq, int requestUserSeq) {
        return createToken(new DownloadPayload(
                resourceSeq, userSeq, sharedByUserSeq, requestUserSeq, expiresAfter(expire), issuerApiKey()));
    }

    /** 여러 항목 zip 링크 */
    public String createSignedUrlForMulti(LinkedHashSet<MultiDownloadPayload.DownloadItem> items, int requestUserSeq) {
        return createToken(new MultiDownloadPayload(items, requestUserSeq, expiresAfter(expire), issuerApiKey()));
    }

    /** 파일 버전 링크 — 이어받기 동안 살아 있다 */
    public String createSignedUrlForVersion(
            Long resourceSeq, Long resourceVersionSeq, Integer sharedByUserSeq, int requestUserSeq) {
        return createToken(new VersionDownloadPayload(
                resourceSeq,
                resourceVersionSeq,
                sharedByUserSeq,
                requestUserSeq,
                expiresAfter(resumableExpire),
                issuerApiKey()));
    }

    /** 링크를 쓸 때 키가 아직 유효한지 확인하도록({@link DownloadTokenAccessGuard}) 발급한 키를 함께 싣는다 */
    private static ApiKeyRef issuerApiKey() {
        var issuer = SecurityUtil.getUserDetails();
        return issuer == null ? null : issuer.getApiKey();
    }

    private static long expiresAfter(Duration ttl) {
        return System.currentTimeMillis() + ttl.toMillis();
    }

    private String createToken(Object payload) {
        try {
            String json = objectMapper.writeValueAsString(payload);
            String payloadBase64 =
                    Base64.getUrlEncoder().withoutPadding().encodeToString(json.getBytes(StandardCharsets.UTF_8));
            String signature = sign(payloadBase64);
            return payloadBase64 + "." + signature;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to create download token", e);
        }
    }

    /**
     * token 검증 + payload 반환. 형식·서명·내용·만료 중 하나라도 맞지 않으면
     * {@link ResourceErrorCode#INVALID_DOWNLOAD_TOKEN}(400) — 링크를 고치거나 다시 받아야 하는 클라이언트 쪽 문제다
     */
    public DownloadPayload validateAndParse(String token) {
        DownloadPayload payload = parse(token, DownloadPayload.class);
        validateExpiration(payload.expiresAt());
        return payload;
    }

    public MultiDownloadPayload validateAndParseMulti(String token) {
        MultiDownloadPayload payload = parse(token, MultiDownloadPayload.class);
        validateExpiration(payload.expiresAt());
        return payload;
    }

    public VersionDownloadPayload validateAndParseVersion(String token) {
        VersionDownloadPayload payload = parse(token, VersionDownloadPayload.class);
        validateExpiration(payload.expiresAt());
        return payload;
    }

    private <T> T parse(String token, Class<T> type) {
        String json = extractJsonAfterVerify(token);
        try {
            return objectMapper.readValue(json, type);
        } catch (Exception e) {
            throw invalidToken("payload");
        }
    }

    /** 공통 만료 체크 */
    private void validateExpiration(long expiresAt) {
        if (expiresAt < System.currentTimeMillis()) {
            throw invalidToken("expired");
        }
    }

    /** 공통 토큰 파싱 & 서명 검증 */
    private String extractJsonAfterVerify(String token) {
        // limit -1: 뒤쪽 빈 조각도 센다 — 버리면 "토큰." 도 통과해, 문자열로 세는 토큰별 사용 제한을 피할 수 있다
        String[] parts = token == null ? new String[0] : token.split("\\.", -1);
        if (parts.length != 2) {
            throw invalidToken("format");
        }

        String payloadBase64 = parts[0];
        String signature = parts[1];

        if (!constantTimeEquals(signature, sign(payloadBase64))) {
            throw invalidToken("signature");
        }

        try {
            return new String(Base64.getUrlDecoder().decode(payloadBase64), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw invalidToken("payload");
        }
    }

    /** 실패 사유는 로그 context 에만 남긴다(응답은 같은 코드 — 어느 단계에서 틀렸는지 알려 주지 않는다) */
    private static ApiRuntimeException invalidToken(String reason) {
        return ApiRuntimeException.type(ResourceErrorCode.INVALID_DOWNLOAD_TOKEN)
                .with("reason", reason);
    }

    /** HMAC 서명 */
    private String sign(String payloadBase64) {
        try {
            Mac mac = (Mac) macTemplate.clone();
            byte[] raw = mac.doFinal(payloadBase64.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to sign payload", e);
        }
    }

    /** Constant time 비교 */
    private boolean constantTimeEquals(String a, String b) {
        if (a.length() != b.length()) return false;
        int diff = 0;
        for (int i = 0; i < a.length(); i++) diff |= a.charAt(i) ^ b.charAt(i);
        return diff == 0;
    }
}
