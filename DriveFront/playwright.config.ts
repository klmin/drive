import { defineConfig, devices } from '@playwright/test';

/** E2E — 스택은 `bash tests/e2e/stack.sh up` 으로 먼저 띄운다(tests/e2e/README.md) */
export const BASE_URL = process.env.E2E_BASE_URL ?? 'http://localhost:18080';

export default defineConfig({
    testDir: 'tests/e2e',
    outputDir: process.env.E2E_OUTPUT_DIR ?? 'test-results',
    timeout: 45_000,
    expect: { timeout: 10_000 },
    fullyParallel: false,
    workers: 3,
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
