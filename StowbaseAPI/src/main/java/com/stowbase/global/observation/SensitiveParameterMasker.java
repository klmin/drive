package com.thinkfree.drive.global.observation;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 로그·트레이스에 남는 URL 에서 토큰·티켓·진입 키·OAuth code/state·서명 값을 {@value #MASK} 로 가린다
 * (공유 링크 {@code t}, 다운로드 토큰 {@code dt}, 슈퍼관리자 진입 {@code key}, WebOffice {@code ticket}, presigned {@code X-Amz-*} 등).
 * <ul>
 *   <li>쿼리스트링뿐 아니라 URL 이 섞인 로그 한 줄도 받는다. 값은 {@code &}·공백·큰따옴표에서 끝난다.</li>
 *   <li>다른 파라미터 값에 인코딩돼 들어간 URL 도 본다 — {@code redirect=%2Fs%3Ft%3Dabc} → {@code redirect=%2Fs%3Ft%3D***}.</li>
 *   <li>경로에 토큰이 들어가는 공유 링크 조회({@code /shares/link/{token}})도 가린다.</li>
 * </ul>
 * observability/alloy(Loki)의 액세스 로그 마스킹도 같은 이름 목록을 쓴다 — 함께 고친다.
 */
public final class SensitiveParameterMasker {

    static final String MASK = "***";

    /** 이름이 정확히 같으면 가린다(소문자 비교) */
    private static final Set<String> SENSITIVE_NAMES =
            Set.of("t", "dt", "key", "code", "state", "ticket", "sig", "otp", "session_state");

    /** 이름에 들어 있으면 가린다(소문자 비교) — access_token, id_token, client_secret, x-amz-signature, x-amz-credential 등 */
    private static final List<String> SENSITIVE_PARTS =
            List.of("token", "secret", "password", "passwd", "signature", "credential", "apikey", "api_key", "x-amz-");

    /** 구분자·등호는 여러 번 인코딩된 것(%26, %2526 …)까지 본다 */
    private static final String SEPARATOR = "[?&]|%(?:25)*(?:3F|26)";

    private static final String EQUALS = "=|%(?:25)*3D";

    private static final Pattern PARAMETER = Pattern.compile(
            "(?:^|" + SEPARATOR + ")(?<name>(?:(?!" + SEPARATOR + "|" + EQUALS + ")[^\\s\"])+)(?<equals>" + EQUALS
                    + ")",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern VALUE_END = Pattern.compile("[&\\s\"]|$");

    private static final Pattern ENCODED_VALUE_END = Pattern.compile("[&\\s\"]|%(?:25)*26|$", Pattern.CASE_INSENSITIVE);

    private static final Pattern PATH_TOKEN = Pattern.compile("(/shares/link/)[^/?\\s\"]+");

    private SensitiveParameterMasker() {}

    /** {@code a=1&t=abc} → {@code a=1&t=***}. 원래 인코딩은 그대로 두고 값만 바꾼다 */
    public static String mask(String text) {
        StringBuilder masked = new StringBuilder(text.length());
        Matcher parameter = PARAMETER.matcher(text);
        int copied = 0;
        int from = 0;
        while (parameter.find(from)) {
            from = parameter.end();
            if (isSensitive(parameter.group("name"))) {
                boolean encoded = !parameter.group("equals").equals("=");
                masked.append(text, copied, from).append(MASK);
                Matcher end = (encoded ? ENCODED_VALUE_END : VALUE_END).matcher(text);
                copied = from = end.find(from) ? end.start() : text.length();
            }
        }
        masked.append(text, copied, text.length());
        return PATH_TOKEN.matcher(masked).replaceAll("$1" + Matcher.quoteReplacement(MASK));
    }

    static boolean isSensitive(String rawName) {
        String name = decode(rawName).toLowerCase(Locale.ROOT);
        return SENSITIVE_NAMES.contains(name) || SENSITIVE_PARTS.stream().anyMatch(name::contains);
    }

    private static String decode(String value) {
        try {
            return URLDecoder.decode(value, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return value;
        }
    }
}
