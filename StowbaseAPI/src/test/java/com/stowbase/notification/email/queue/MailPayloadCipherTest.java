package com.stowbase.notification.email.queue;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Locale;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class MailPayloadCipherTest {

    private static final MailMessage RESET =
            new MailMessage.PasswordReset(1, Locale.KOREAN, "a@example.com", "사용자", "Stowbase", "reset-token");

    private final MailPayloadCipher cipher = cipher("test-download-secret-key-0123456789");

    @Test
    void 암호화한_내용을_그대로_되돌리고_같은_내용도_매번_다른_암호문이_된다() {
        String first = cipher.encrypt(RESET);

        assertThat(cipher.encrypt(RESET)).isNotEqualTo(first);
        assertThat(cipher.decrypt(new MailLane(1, MailType.PASSWORD_RESET), first))
                .isEqualTo(RESET);
    }

    @Test
    void 다른_테넌트나_다른_종류의_행으로_옮긴_암호문은_풀리지_않는다() {
        String payload = cipher.encrypt(RESET);

        assertThatThrownBy(() -> cipher.decrypt(new MailLane(2, MailType.PASSWORD_RESET), payload))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> cipher.decrypt(new MailLane(1, MailType.USER_REGISTERED), payload))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void 키가_다르면_풀리지_않는다() {
        String payload = cipher("0000000000000000000000000000000").encrypt(RESET);

        assertThatThrownBy(() -> cipher.decrypt(new MailLane(1, MailType.PASSWORD_RESET), payload))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void 비밀값이_든_메일은_문자열로_찍어도_값이_나오지_않는다() {
        var registered = new MailMessage.UserRegistered(1, Locale.KOREAN, "a@example.com", "Stowbase", "initial-pw");

        assertThat(RESET.toString()).doesNotContain("reset-token", "a@example.com");
        assertThat(registered.toString()).doesNotContain("initial-pw", "a@example.com");
    }

    private static MailPayloadCipher cipher(String key) {
        return new MailPayloadCipher(JsonMapper.builder().build(), key);
    }
}
