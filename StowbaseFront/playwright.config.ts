import dns from 'node:dns';
import { defineConfig, devices } from '@playwright/test';

/** E2E — 스택은 `bash tests/e2e/stack.sh up` 으로 먼저 띄운다(tests/e2e/README.md) */
export const BASE_URL = process.env.E2E_BASE_URL ?? 'http://localhost:18080';

/** 테넌트 호스트(`acme.localhost`)를 브라우저는 스스로 루프백으로 풀지만 Node(준비용 API 호출)는 OS 에 따라 못 푼다 */
const { lookup } = dns.promises;
dns.promises.lookup = ((host: string, ...rest: []) =>
    lookup(host.endsWith('.localhost') ? 'localhost' : host, ...rest)) as typeof lookup;

export default defineConfig({
    testDir: 'tests/e2e',
    outputDir: process.env.E2E_OUTPUT_DIR ?? 'test-results',
    timeout: 45_000,
    expect: { timeout: 10_000 },
    fullyParallel: false,
    workers: 3,
    // CI 러너가 느려 생긴 실패만 거른다 — 두 번째에 통과한 테스트는 flaky 로 표시된다
    retries: process.env.CI ? 1 : 0,
    reporter: [['list']],
    use: {
        baseURL: BASE_URL,
        actionTimeout: 10_000,
        locale: 'ko-KR',
        timezoneId: 'Asia/Seoul',
        viewport: { width: 1440, height: 900 },
        screenshot: 'only-on-failure',
    },
    projects: [
        { name: 'setup', testMatch: /setup\.ts$/ },
        {
            name: 'chromium',
            testMatch: /\.spec\.ts$/,
            use: { ...devices['Desktop Chrome'], viewport: { width: 1440, height: 900 } },
            dependencies: ['setup'],
        },
    ],
});
