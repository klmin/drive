package com.stowbase.notification.email.queue;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * 대기열에 두는 메일 내용의 암호화(AES-256-GCM, 메일마다 새 nonce).
 * 키는 다운로드 토큰 서명 키에서 용도를 달리해 뽑는다. SMTP 비밀번호 키는 쓰지 않는다 — 기존 설치처는 예전 jar 에 공개된 내장값을 이어 쓴다.
 * 테넌트·종류를 인증 데이터로 묶어, 암호문을 다른 테넌트·종류의 행으로 옮기면 풀리지 않는다.
 */
@Component
public class MailPayloadCipher {

    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final String KEY_PURPOSE = "stowbase-mail-queue-v1";
    private static final int NONCE_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final SecureRandom random = new SecureRandom();
    private final JsonMapper jsonMapper;
    private final SecretKey key;

    public MailPayloadCipher(JsonMapper jsonMapper, @Value("${download.secret.key}") String masterKey) {
        this.jsonMapper = jsonMapper;
        this.key = deriveKey(masterKey);
    }

    public String encrypt(MailMessage message) {
        byte[] nonce = new byte[NONCE_BYTES];
        random.nextBytes(nonce);
        byte[] encrypted =
                run(Cipher.ENCRYPT_MODE, nonce, aad(MailLane.of(message)), jsonMapper.writeValueAsBytes(message));
        return Base64.getEncoder()
                .encodeToString(ByteBuffer.allocate(NONCE_BYTES + encrypted.length)
                        .put(nonce)
                        .put(encrypted)
                        .array());
    }

    public MailMessage decrypt(MailLane lane, String payload) {
        byte[] bytes = Base64.getDecoder().decode(payload);
        byte[] json = run(
                Cipher.DECRYPT_MODE,
                Arrays.copyOf(bytes, NONCE_BYTES),
                aad(lane),
                Arrays.copyOfRange(bytes, NONCE_BYTES, bytes.length));
        return jsonMapper.readValue(json, lane.type().getMessageType());
    }

    private byte[] run(int mode, byte[] nonce, byte[] aad, byte[] input) {
        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(mode, key, new GCMParameterSpec(TAG_BITS, nonce));
            cipher.updateAAD(aad);
            return cipher.doFinal(input);
        } catch (GeneralSecurityException e) {
            throw new IllegalArgumentException("mail payload cipher failed", e);
        }
    }

    private static byte[] aad(MailLane lane) {
        return (lane.tenantSeq() + ":" + lane.type()).getBytes(StandardCharsets.UTF_8);
    }

    private static SecretKey deriveKey(String masterKey) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(masterKey.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return new SecretKeySpec(mac.doFinal(KEY_PURPOSE.getBytes(StandardCharsets.UTF_8)), "AES");
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("mail payload key derivation failed", e);
        }
    }
}
