package com.stowbase.common.httpclient.guard;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.web.util.matcher.IpAddressMatcher;
import org.springframework.stereotype.Component;

/**
 * 외부 요청 대상 IP 판정 — 문자열이 아니라 DNS 로 얻은 실제 IP 로 판단한다({@code 0x7f000001}, 내부 IP 를 가리키는 도메인 등 우회 방지).
 * <ol>
 *     <li>링크로컬(169.254.0.0/16, fe80::/10)과 링크로컬 밖의 클라우드 메타데이터 주소(AWS IPv6 fd00:ec2::254, Alibaba 100.100.100.200) — 항상 차단.
 *         메타데이터 주소에 정상 IdP·SMTP 가 있을 일은 없으므로 가드 꺼짐·allowedCidrs 와 상관없다</li>
 *     <li>IPv4 를 품은 IPv6(NAT64 64:ff9b::/96, 6to4 2002::/16, IPv4 호환 ::a.b.c.d) — 품은 IPv4 를 꺼내 같은 규칙으로 판정</li>
 *     <li>가드 꺼짐 — 그 밖은 모두 통과</li>
 *     <li>내부·특수 대역 — allowedCidrs 에 있으면 통과, 없으면 차단
 *         <ul>
 *             <li>IPv4: loopback·사설망(RFC 1918)·0.0.0.0/8·100.64.0.0/10(CGNAT)·192.0.0.0/24(IETF)·198.18.0.0/15(벤치마크)·
 *                 멀티캐스트·240.0.0.0/4(예약, 255.255.255.255 포함)</li>
 *             <li>IPv6: loopback·::·fc00::/7(ULA)·멀티캐스트·64:ff9b:1::/48(지역 NAT64 — 운영자마다 IPv4 위치가 달라 통째로)</li>
 *         </ul>
 *     </li>
 *     <li>그 밖(공인 IP) — 통과</li>
 * </ol>
 * NAT64 를 통째로 막지 않는 이유: IPv6 전용망은 DNS64 로 공인 IPv4 IdP 에도 64:ff9b::/96 주소로 붙는다. 품은 IPv4 가 공인이면 통과해야 한다.
 */
@Slf4j
@Component
public class OutboundAddressGuard {

    private static final IpAddressMatcher CGNAT = new IpAddressMatcher("100.64.0.0/10");
    private static final IpAddressMatcher IPV6_ULA = new IpAddressMatcher("fc00::/7");
    private static final IpAddressMatcher IPV4_THIS_NETWORK = new IpAddressMatcher("0.0.0.0/8");
    private static final IpAddressMatcher IPV4_IETF = new IpAddressMatcher("192.0.0.0/24");
    private static final IpAddressMatcher IPV4_BENCHMARK = new IpAddressMatcher("198.18.0.0/15");
    /** 예약 대역 — 255.255.255.255(브로드캐스트)도 여기 들어간다 */
    private static final IpAddressMatcher IPV4_RESERVED = new IpAddressMatcher("240.0.0.0/4");

    private static final IpAddressMatcher IPV6_NAT64_LOCAL = new IpAddressMatcher("64:ff9b:1::/48");
    /** 링크로컬이 아닌 클라우드 메타데이터 주소 — ULA·CGNAT 대역이라 가드 꺼짐이면 통과하므로 따로 막는다 */
    private static final List<InetAddress> CLOUD_METADATA = List.of(
            literal("fd00:ec2::254"), // AWS IMDS (IPv6)
            literal("100.100.100.200")); // Alibaba Cloud ECS 메타데이터

    private final boolean enabled;
    private final List<IpAddressMatcher> allowed;

    public OutboundAddressGuard(OutboundGuardProperties properties) {
        this.enabled = properties.enabled();
        this.allowed =
                properties.allowedCidrs().stream().map(IpAddressMatcher::new).toList();
    }

    /**
     * 호스트를 DNS 조회해 허용된 IP 만 돌려준다 — HTTP 연결용({@link GuardedDnsResolver}). 돌려준 IP 로만 연결하므로 차단 대상 IP 는 걸러져도 안전하다.
     * 호스트가 IPv4·IPv6 를 함께 가질 때(예: localhost → 127.0.0.1, ::1) 허용 대역에 한쪽만 넣어도 동작하게 하려는 것. 남는 IP 가 없으면 {@link BlockedAddressException}.
     */
    public InetAddress[] resolveAllowed(String host) throws UnknownHostException {
        InetAddress[] addresses = InetAddress.getAllByName(host);
        InetAddress[] allowedAddresses =
                Arrays.stream(addresses).filter(this::isAllowed).toArray(InetAddress[]::new);
        if (allowedAddresses.length == 0) {
            log.warn(
                    "[OutboundGuard] 내부 주소로의 요청 차단. host : {}, addresses : {}",
                    host,
                    Arrays.stream(addresses).map(InetAddress::getHostAddress).toList());
            throw new BlockedAddressException(host);
        }
        return allowedAddresses;
    }

    /**
     * 호스트를 DNS 조회해 모든 IP 를 검사한다. 하나라도 차단 대상이면 {@link BlockedAddressException}.
     * 연결할 IP 를 고를 수 없는 경로(JavaMail 이 직접 DNS 를 다시 조회하는 SMTP)용 — 어느 IP 로 붙어도 안전해야 하므로 전부 허용이어야 한다.
     */
    public InetAddress[] resolveAndVerify(String host) throws UnknownHostException {
        InetAddress[] addresses = InetAddress.getAllByName(host);
        for (InetAddress address : addresses) {
            if (!isAllowed(address)) {
                log.warn("[OutboundGuard] 내부 주소로의 요청 차단. host : {}, address : {}", host, address.getHostAddress());
                throw new BlockedAddressException(host);
            }
        }
        return addresses;
    }

    public boolean isAllowed(InetAddress address) {
        if (address.isLinkLocalAddress() || CLOUD_METADATA.contains(address)) {
            return false;
        }
        InetAddress embedded = embeddedIpv4(address);
        if (embedded != null) {
            // 64:ff9b::a9fe:a9fe(=169.254.169.254) 처럼 IPv6 겉모습으로 내부 IPv4 에 닿는 우회 — 품은 IPv4 로 판정
            return isAllowed(embedded);
        }
        if (!enabled || !isInternal(address)) {
            return true;
        }
        String ip = address.getHostAddress();
        return allowed.stream().anyMatch(m -> m.matches(ip));
    }

    private static boolean isInternal(InetAddress address) {
        if (address.isLoopbackAddress()
                || address.isAnyLocalAddress()
                || address.isSiteLocalAddress()
                || address.isMulticastAddress()) {
            return true;
        }
        String ip = address.getHostAddress();
        if (address instanceof Inet4Address) {
            return CGNAT.matches(ip)
                    || IPV4_THIS_NETWORK.matches(ip)
                    || IPV4_IETF.matches(ip)
                    || IPV4_BENCHMARK.matches(ip)
                    || IPV4_RESERVED.matches(ip);
        }
        return address instanceof Inet6Address && (IPV6_ULA.matches(ip) || IPV6_NAT64_LOCAL.matches(ip));
    }

    /**
     * IPv6 주소가 품은 IPv4 — 없으면 null.
     * <ul>
     *     <li>NAT64 well-known 64:ff9b::/96 (RFC 6052) — 마지막 32비트</li>
     *     <li>6to4 2002::/16 (RFC 3056) — 16~48비트</li>
     *     <li>IPv4 호환 ::a.b.c.d (RFC 4291, 폐기됨) — 마지막 32비트. ::, ::1 은 제외(각각 any·loopback 으로 판정)</li>
     * </ul>
     * IPv4 매핑 ::ffff:a.b.c.d 는 JDK 가 이미 Inet4Address 로 바꿔 주므로 여기 오지 않는다.
     */
    static InetAddress embeddedIpv4(InetAddress address) {
        if (!(address instanceof Inet6Address)) {
            return null;
        }
        byte[] b = address.getAddress();
        try {
            if (b[0] == 0x00 && b[1] == 0x64 && b[2] == (byte) 0xff && b[3] == (byte) 0x9b && allZero(b, 4, 12)) {
                return InetAddress.getByAddress(Arrays.copyOfRange(b, 12, 16));
            }
            if (b[0] == 0x20 && b[1] == 0x02) {
                return InetAddress.getByAddress(Arrays.copyOfRange(b, 2, 6));
            }
            if (allZero(b, 0, 12) && !(address.isAnyLocalAddress() || address.isLoopbackAddress())) {
                return InetAddress.getByAddress(Arrays.copyOfRange(b, 12, 16));
            }
        } catch (UnknownHostException e) {
            // 4바이트 배열이라 일어나지 않는다
            throw new IllegalStateException(e);
        }
        return null;
    }

    /** IP 리터럴만 넘기므로 DNS 조회는 일어나지 않는다 */
    private static InetAddress literal(String ip) {
        try {
            return InetAddress.getByName(ip);
        } catch (UnknownHostException e) {
            throw new IllegalStateException(e);
        }
    }

    private static boolean allZero(byte[] b, int from, int to) {
        for (int i = from; i < to; i++) {
            if (b[i] != 0) {
                return false;
            }
        }
        return true;
    }

    /** 차단 — HttpClient DnsResolver 계약에 맞춰 UnknownHostException 으로 던진다(RestClient 에서는 ResourceAccessException). */
    public static class BlockedAddressException extends UnknownHostException {
        public BlockedAddressException(String host) {
            super("outbound request to internal address blocked: " + host);
        }
    }
}
