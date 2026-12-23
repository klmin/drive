import path from 'node:path';
import { BASE_URL } from '../../../playwright.config';

/** 테스트 계정 — stack.sh 가 시드 계정 비밀번호를, setup.ts 가 나머지 계정을 같은 값으로 만든다 */
export const PASSWORD = 'LoadTest!2026';
export const TENANT = 'acme';

/** 테넌트를 경로로 가리는 스택인지(stack.sh 와 같은 변수). 기본은 호스트로 가린다 */
export const PATH_MODE = process.env.E2E_TENANT_MODE === 'PATH';

/** 테넌트 주소 — `http://acme.localhost:18080`, PATH 모드는 `http://localhost:18080/t/acme` */
export const tenantBase = (slug: string): string =>
    PATH_MODE ? `${BASE_URL}/t/${slug}` : BASE_URL.replace('://', `://${slug}.`);

export const accounts = {
    superAdmin: { id: 'superadmin', role: 'SUPER_ADMIN', login: '/superadmin/login/' },
    admin: { id: 'admin', role: 'ADMIN', login: '/admin/login/' },
    alice: { id: 'alice@e2e.test', role: 'USER', login: '/login/' },
    bob: { id: 'bob@e2e.test', role: 'USER', login: '/login/' },
    acmeAdmin: {
        id: 'admin@acme.test',
        role: 'ADMIN',
        login: `${tenantBase(TENANT)}/admin/login/`,
    },
    acmeUser: { id: 'carol@acme.test', role: 'USER', login: `${tenantBase(TENANT)}/login/` },
} as const;

export type AccountName = keyof typeof accounts;

const stateDir = path.resolve('test-results/.auth');

/** setup 이 화면으로 로그인해 저장한 브라우저 상태(쿠키) */
export const stateOf = (name: AccountName): string => path.join(stateDir, `${name}.json`);
