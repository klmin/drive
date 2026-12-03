package com.thinkfree.drive.download.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.thinkfree.drive.download.token.DownloadPayload;
import com.thinkfree.drive.download.token.MultiDownloadPayload;
import com.thinkfree.drive.download.token.VersionDownloadPayload;
import com.thinkfree.drive.global.exception.ApiRuntimeException;
import com.thinkfree.drive.resource.exception.ResourceErrorCode;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashSet;

@Service
@RequiredArgsConstructor
public class DownloadTokenService {

    @Value("${download.secret.key}")
    private String secretKey;

    @Value("${download.expire}")
    private Duration expire;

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

    /** 단기 다운로드용 signed URL token 생성 */
    public String createSignedUrl(Long resourceSeq, Integer userSeq, Integer sharedByUserSeq, int requestUserSeq) {
        long now = System.currentTimeMillis();
        long exp = now + (expire.toMillis());

        DownloadPayload payload = new DownloadPayload(
                resourceSeq,
                userSeq,
                sharedByUserSeq,
                requestUserSeq,
                exp
        );

        return createToken(payload);
    }

    public String createSignedUrlForMulti(LinkedHashSet<MultiDownloadPayload.DownloadItem> items,
                                          int requestUserSeq) {

        long now = System.currentTimeMillis();
        long exp = now + (expire.toMillis());

        MultiDownloadPayload payload = new MultiDownloadPayload(items, requestUserSeq, exp);

        return createToken(payload);
    }

    public String createSignedUrlForVersion(Long resourceSeq, Long resourceVersionSeq, Integer sharedByUserSeq, int requestUserSeq) {
        long now = System.currentTimeMillis();
        long exp = now + (expire.toMillis());

        VersionDownloadPayload payload = new VersionDownloadPayload(
                resourceSeq,
                resourceVersionSeq,
                sharedByUserSeq,
                requestUserSeq,
                exp
        );

        return createToken(payload);
    }

    private String createToken(Object payload) {
        try {
            String json = objectMapper.writeValueAsString(payload);
            String payloadBase64 = Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(json.getBytes(StandardCharsets.UTF_8));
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
        String[] parts = token == null ? new String[0] : token.split("\\.");
        if (parts.length != 2) {
            throw invalidToken("format");
        }

        String payloadBase64 = parts[0];
        String signature = parts[1];

        if (!constantTimeEquals(signature, sign(payloadBase64))) {
            throw invalidToken("signature");
        }

        try {
            return new String(
                    Base64.getUrlDecoder().decode(payloadBase64),
                    StandardCharsets.UTF_8
            );
        } catch (Exception e) {
            throw invalidToken("payload");
        }
    }

    /** 실패 사유는 로그 context 에만 남긴다(응답은 같은 코드 — 어느 단계에서 틀렸는지 알려 주지 않는다) */
    private static ApiRuntimeException invalidToken(String reason) {
        return ApiRuntimeException.type(ResourceErrorCode.INVALID_DOWNLOAD_TOKEN).with("reason", reason);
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
