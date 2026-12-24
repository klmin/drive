package com.stowbase.common.httpclient.guard;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** IP 리터럴만 써서 DNS 없이 판정 규칙을 검사한다. */
class OutboundAddressGuardTest {

    private static OutboundAddressGuard guard(boolean enabled, String... allowed) {
        return new OutboundAddressGuard(new OutboundGuardProperties(enabled, List.of(allowed)));
    }

    @Nested
    @DisplayName("가드 꺼짐(기본) — 링크로컬·메타데이터 주소만 차단")
    class Disabled {
        @ParameterizedTest
        @ValueSource(strings = {"8.8.8.8", "10.0.0.1", "192.168.1.1", "127.0.0.1", "::1"})
        void allowsEverythingButLinkLocal(String ip) {
            assertThatCode(() -> guard(false).resolveAndVerify(ip)).doesNotThrowAnyException();
        }

        @ParameterizedTest
        @ValueSource(strings = {"169.254.169.254", "169.254.0.1", "fe80::1"})
        void blocksLinkLocal(String ip) {
            assertThatThrownBy(() -> guard(false).resolveAndVerify(ip))
                    .isInstanceOf(OutboundAddressGuard.BlockedAddressException.class);
        }
    }

    @Nested
    @DisplayName("가드 켜짐 — 내부 대역 차단, 공인 IP 통과")
    class Enabled {
        @ParameterizedTest
        @ValueSource(strings = {"8.8.8.8", "1.1.1.1", "2001:4860:4860::8888"})
        void allowsPublic(String ip) {
            assertThatCode(() -> guard(true).resolveAndVerify(ip)).doesNotThrowAnyException();
        }

        @ParameterizedTest
        @ValueSource(
                strings = {
                    "127.0.0.1",
                    "0.0.0.0",
                    "10.0.0.1",
                    "172.16.0.1",
                    "172.31.255.255",
                    "192.168.1.1",
                    "100.64.0.1",
                    "224.0.0.1",
                    "255.255.255.255",
                    "169.254.169.254",
                    "::1",
                    "::",
                    "fc00::1",
                    "fd12:3456::1",
                    "fe80::1",
                    "2130706433",
                    "::ffff:127.0.0.1",
                    "::ffff:10.0.0.1"
                })
        void blocksInternal(String ip) {
            assertThatThrownBy(() -> guard(true).resolveAndVerify(ip))
                    .isInstanceOf(OutboundAddressGuard.BlockedAddressException.class);
        }
    }

    @Nested
    @DisplayName("특수 대역 · IPv4 를 품은 IPv6(NAT64·6to4·IPv4 호환)")
    class SpecialAndEmbedded {
        @ParameterizedTest
        @ValueSource(
                strings = {
                    "192.0.0.1",
                    "198.18.0.1",
                    "198.19.255.255",
                    "240.0.0.1",
                    "250.1.2.3",
                    "64:ff9b::a00:5",
                    "64:ff9b::10.0.0.5",
                    "64:ff9b::127.0.0.1",
                    "64:ff9b::a9fe:a9fe",
                    "2002:a00:5::1",
                    "2002:7f00:1::",
                    "::10.0.0.5",
                    "::127.0.0.2",
                    "64:ff9b:1::1",
                    "64:ff9b:1:abcd::8.8.8.8"
                })
        void blocksWhenEnabled(String ip) {
            assertThatThrownBy(() -> guard(true).resolveAndVerify(ip))
                    .isInstanceOf(OutboundAddressGuard.BlockedAddressException.class);
        }

        @ParameterizedTest
        @DisplayName("품은 IPv4 가 공인이면 통과 — IPv6 전용망의 NAT64 로 공인 IdP 에 붙는 경우")
        @ValueSource(strings = {"64:ff9b::808:808", "64:ff9b::8.8.8.8", "2002:808:808::1", "::8.8.8.8"})
        void allowsEmbeddedPublic(String ip) {
            assertThatCode(() -> guard(true).resolveAndVerify(ip)).doesNotThrowAnyException();
        }

        @ParameterizedTest
        @DisplayName("가드가 꺼져 있어도 품은 IPv4 가 링크로컬(메타데이터)이면 차단")
        @ValueSource(strings = {"64:ff9b::169.254.169.254", "2002:a9fe:a9fe::1", "::169.254.169.254"})
        void blocksEmbeddedLinkLocalEvenWhenDisabled(String ip) {
            assertThatThrownBy(() -> guard(false).resolveAndVerify(ip))
                    .isInstanceOf(OutboundAddressGuard.BlockedAddressException.class);
        }

        @ParameterizedTest
        @DisplayName("allowed-cidrs 는 품은 IPv4 에도 적용된다")
        @ValueSource(strings = {"64:ff9b::10.20.0.5", "2002:a14:5::1"})
        void allowedCidrAppliesToEmbedded(String ip) {
            assertThatCode(() -> guard(true, "10.20.0.0/16").resolveAndVerify(ip))
                    .doesNotThrowAnyException();
        }
    }

    @Nested
    @DisplayName("allowed-cidrs — 내부 대역 예외 허용, 링크로컬은 여전히 차단")
    class Allowed {
        @ParameterizedTest
        @ValueSource(strings = {"10.20.3.4", "10.20.255.1", "192.168.10.5"})
        void allowsListed(String ip) {
            assertThatCode(() -> guard(true, "10.20.0.0/16", "192.168.10.5/32").resolveAndVerify(ip))
                    .doesNotThrowAnyException();
        }

        @ParameterizedTest
        @ValueSource(strings = {"10.21.0.1", "192.168.10.6", "127.0.0.1"})
        void blocksUnlisted(String ip) {
            assertThatThrownBy(
                            () -> guard(true, "10.20.0.0/16", "192.168.10.5/32").resolveAndVerify(ip))
                    .isInstanceOf(OutboundAddressGuard.BlockedAddressException.class);
        }

        @ParameterizedTest
        @ValueSource(strings = {"169.254.169.254"})
        void linkLocalCannotBeAllowed(String ip) {
            assertThatThrownBy(() -> guard(true, "169.254.0.0/16").resolveAndVerify(ip))
                    .isInstanceOf(OutboundAddressGuard.BlockedAddressException.class);
        }
    }

    @Nested
    @DisplayName("링크로컬 밖의 클라우드 메타데이터 주소 — 가드 꺼짐·allowed-cidrs 와 상관없이 차단")
    class CloudMetadata {
        @ParameterizedTest
        @ValueSource(
                strings = {
                    "fd00:ec2::254",
                    "fd00:ec2:0:0:0:0:0:254",
                    "100.100.100.200",
                    "64:ff9b::100.100.100.200",
                    "2002:6464:64c8::1",
                    "::ffff:100.100.100.200"
                })
        void blockedWhenDisabled(String ip) {
            assertThatThrownBy(() -> guard(false).resolveAndVerify(ip))
                    .isInstanceOf(OutboundAddressGuard.BlockedAddressException.class);
        }

        @ParameterizedTest
        @ValueSource(strings = {"fd00:ec2::254", "100.100.100.200"})
        void cannotBeAllowed(String ip) {
            assertThatThrownBy(() -> guard(true, "fd00::/8", "100.64.0.0/10").resolveAndVerify(ip))
                    .isInstanceOf(OutboundAddressGuard.BlockedAddressException.class);
        }

        @ParameterizedTest
        @DisplayName("이웃 주소는 기존 규칙대로 — 가드 꺼짐이면 통과")
        @ValueSource(strings = {"fd00:ec2::253", "100.100.100.201", "100.100.2.136"})
        void neighborsFollowNormalRules(String ip) {
            assertThatCode(() -> guard(false).resolveAndVerify(ip)).doesNotThrowAnyException();
        }
    }

    @Nested
    @DisplayName("resolveAllowed — 허용된 IP 만 남김(HTTP 연결용)")
    class ResolveAllowed {
        @org.junit.jupiter.api.Test
        @DisplayName("localhost 가 127.0.0.1·::1 로 조회돼도 127.0.0.0/8 만 허용하면 IPv4 만 남기고 통과")
        void keepsOnlyAllowedFamily() throws Exception {
            var addresses = guard(true, "127.0.0.0/8").resolveAllowed("localhost");
            org.assertj.core.api.Assertions.assertThat(addresses)
                    .isNotEmpty()
                    .allSatisfy(a -> org.assertj.core.api.Assertions.assertThat(a.getHostAddress())
                            .startsWith("127."));
        }

        @org.junit.jupiter.api.Test
        @DisplayName("허용된 IP 가 하나도 없으면 차단")
        void blocksWhenNoneAllowed() {
            assertThatThrownBy(() -> guard(true).resolveAllowed("localhost"))
                    .isInstanceOf(OutboundAddressGuard.BlockedAddressException.class);
        }
    }
}
