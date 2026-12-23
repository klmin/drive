import { once } from 'node:events';
import { createServer } from 'node:http';
import type { AddressInfo } from 'node:net';
import { generateKeyPairSync, randomUUID, sign } from 'node:crypto';

const KID = 'e2e';
export const CLIENT_ID = 'e2e-client';

/**
 * 테스트용 외부 로그인 시스템 — OIDC IdP(동의 화면 없이 바로 돌려보낸다)와 JWT 로그인 포털(`/portal`).
 * 백엔드도 이 주소를 부르므로 스택이 같은 컴퓨터에서 돌아야 한다
 */
export async function startIdp(email: string) {
    const { publicKey, privateKey } = generateKeyPairSync('rsa', { modulusLength: 2048 });
    const nonces = new Map<string, string>();
    const state = { deny: false, jwtLoginUrl: '', newTab: false };

    const server = createServer((req, res) => {
        const url = new URL(req.url ?? '/', issuer);
        const json = (value: unknown) => {
            res.setHeader('Content-Type', 'application/json');
            res.end(JSON.stringify(value));
        };
        const redirect = (to: string) => res.writeHead(302, { Location: to }).end();

        switch (url.pathname) {
            case '/.well-known/openid-configuration':
                return json({
                    issuer,
                    authorization_endpoint: `${issuer}/authorize`,
                    token_endpoint: `${issuer}/token`,
                    jwks_uri: `${issuer}/jwks`,
                    id_token_signing_alg_values_supported: ['RS256'],
                });
            case '/jwks':
                return json({
                    keys: [
                        {
                            ...publicKey.export({ format: 'jwk' }),
                            kid: KID,
                            alg: 'RS256',
                            use: 'sig',
                        },
                    ],
                });
            case '/authorize': {
                const back = new URL(url.searchParams.get('redirect_uri') ?? '');
                back.searchParams.set('state', url.searchParams.get('state') ?? '');
                if (state.deny) {
                    back.searchParams.set('error', 'access_denied');
                } else {
                    const code = randomUUID();
                    nonces.set(code, url.searchParams.get('nonce') ?? '');
                    back.searchParams.set('code', code);
                }
                return redirect(back.href);
            }
            case '/token': {
                let form = '';
                req.on('data', chunk => (form += chunk));
                req.on('end', () => {
                    const code = new URLSearchParams(form).get('code') ?? '';
                    json({
                        access_token: 'e2e',
                        token_type: 'Bearer',
                        id_token: issue({ nonce: nonces.get(code) }),
                    });
                });
                return;
            }
            case '/portal':
                if (state.newTab) {
                    res.setHeader('Content-Type', 'text/html; charset=utf-8');
                    return res.end('<a href="/portal/open" target="_blank">드라이브 열기</a>');
                }
            // fallthrough
            case '/portal/open':
                return redirect(`${state.jwtLoginUrl}?t=${issue()}`);
            default:
                res.writeHead(204).end();
        }
    }).listen(0, '127.0.0.1');
    await once(server, 'listening');
    const issuer = `http://127.0.0.1:${(server.address() as AddressInfo).port}`;

    /** RS256 으로 서명한 토큰 */
    const issue = (claims: object = {}): string => {
        const now = Math.floor(Date.now() / 1000);
        const encode = (value: object) => Buffer.from(JSON.stringify(value)).toString('base64url');
        const input = [
            { alg: 'RS256', typ: 'JWT', kid: KID },
            { iss: issuer, aud: CLIENT_ID, sub: email, email, iat: now, exp: now + 300, ...claims },
        ]
            .map(encode)
            .join('.');
        return `${input}.${sign('sha256', Buffer.from(input), privateKey).toString('base64url')}`;
    };

    return {
        issuer,
        publicKey: publicKey.export({ format: 'der', type: 'spki' }).toString('base64'),
        /** `deny` 면 로그인을 거절한 것으로 돌려보내고, `jwtLoginUrl` 은 포털이 토큰을 들려 보낼 드라이브 주소다. `newTab` 이면 포털이 새 탭으로 연다 */
        state,
        close: () => server.close(),
    };
}
