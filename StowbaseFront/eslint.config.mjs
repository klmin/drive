import { readdirSync } from 'node:fs';
import react from 'eslint-plugin-react';
import reactHooks from 'eslint-plugin-react-hooks';
import prettierRecommended from 'eslint-plugin-prettier/recommended';
import tseslint from 'typescript-eslint';

const FEATURES = readdirSync(new URL('./features', import.meta.url));

const ROUTER_PATHS = [
    {
        name: 'react-router',
        importNames: ['useNavigate', 'useLocation', 'Link', 'NavLink', 'Navigate'],
        message: "'@/shared/hooks/useRouter' 를 사용하세요.",
    },
];

const restrictImports = (patterns = [], paths = ROUTER_PATHS) => ['error', { paths, patterns }];

const noImportFrom = (...folders) => ({
    regex: `^(@/|(\\.\\./)+)(${folders.join('|')})(/|$)`,
    message: `이 폴더에서는 ${folders.join('·')} 를 참조하지 않습니다(StowbaseFront/AGENTS.md "폴더 구조").`,
});

/** `@/features/다른기능` 과 `../../다른기능` 을 막는다 */
const noOtherFeature = self => ({
    regex: `^(@/|(\\.\\./)+)(features/)?(${FEATURES.filter(f => f !== self).join('|')})(/|$)`,
    message:
        '다른 기능을 직접 참조하지 않습니다. 함께 쓰는 것은 shared 로 올리거나 app 에서 넘기세요.',
});

const SHARED_BOUNDARY = [noImportFrom('app', 'features', 'pages')];

export default [
    react.configs.flat.recommended,
    react.configs.flat['jsx-runtime'],
    {
        plugins: { 'react-hooks': reactHooks },
        rules: {
            ...reactHooks.configs.recommended.rules,
            'react/prop-types': 'off', // 타입으로 검사한다
        },
        settings: { react: { version: 'detect' } },
    },
    // TS 로 옮긴 파일만 — 타입 정보가 필요한 규칙은 strict 단계(docs/design/typescript-migration.md §6)
    ...tseslint.configs.recommended.map(c => ({ ...c, files: ['**/*.{ts,tsx}'] })),
    {
        ignores: [
            '.next/**', // 전환 전 산출물이 남아 있을 수 있다
            'out/**',
            'build/**',
            'node/**',
            'test-results/**',
            'node_modules/**',
            '.claude/**',
            'public/mockServiceWorker.js',
            'types/*.gen.ts', // docs/openapi 에서 생성(npm run api:types) — 손대지 않는다
        ],
    },
    {
        files: ['**/*.{js,ts,jsx,tsx}'],
        languageOptions: {
            ecmaVersion: 'latest',
            sourceType: 'module',
        },
        rules: {
            quotes: ['error', 'single', { avoidEscape: true }],
            semi: ['error', 'always'],
        },
    },
    prettierRecommended,
    {
        // Windows(core.autocrlf) 체크아웃의 CRLF 는 위반으로 보지 않음
        rules: { 'prettier/prettier': ['error', { endOfLine: 'auto' }] },
    },
    {
        // 테넌트 경로(/t/{slug}) 누락 방지 — 화면 이동은 shared/hooks/useRouter 만 사용
        files: ['**/*.{js,jsx,ts,tsx}'],
        rules: {
            'no-restricted-imports': restrictImports(),
            // 예외는 이유를 적은 eslint-disable-next-line 으로 표시한다(StowbaseFront/AGENTS.md)
            'no-restricted-syntax': [
                'error',
                {
                    selector:
                        "AssignmentExpression[left.object.object.name='window'][left.object.property.name='location'][left.property.name='href'][right.callee.name!='tenantHref']",
                    message: 'window.location 직접 이동 — 테넌트 경로라면 tenantHref 로 감싸세요.',
                },
                {
                    selector:
                        "CallExpression[callee.object.object.name='window'][callee.object.property.name='location'][callee.property.name=/^(assign|replace)$/][arguments.0.callee.name!='tenantHref']",
                    message: 'window.location 직접 이동 — 테넌트 경로라면 tenantHref 로 감싸세요.',
                },
            ],
        },
    },
    // 폴더 경계 — 뒤 설정이 앞 설정의 no-restricted-imports 를 통째로 덮으므로 모두 restrictImports 로 만든다
    {
        files: ['pages/**'],
        rules: { 'no-restricted-imports': restrictImports([noImportFrom('app')]) },
    },
    {
        files: ['shared/**', 'types/**'],
        rules: { 'no-restricted-imports': restrictImports(SHARED_BOUNDARY) },
    },
    ...FEATURES.map(feature => ({
        files: [`features/${feature}/**`],
        rules: {
            'no-restricted-imports': restrictImports([
                noImportFrom('app', 'pages'),
                noOtherFeature(feature),
            ]),
        },
    })),
    {
        // 래퍼 자신은 react-router 를 직접 쓴다
        files: ['shared/hooks/useRouter.ts'],
        rules: { 'no-restricted-imports': restrictImports(SHARED_BOUNDARY, []) },
    },
    {
        files: ['app/routing/**'],
        rules: { 'no-restricted-imports': 'off' },
    },
    {
        // 슈퍼관리자는 테넌트 경로 대상 아님
        files: [
            'pages/superadmin/**',
            'features/super-admin/**',
            'app/layout/SuperAdminAuthLayout.tsx',
        ],
        rules: { 'no-restricted-syntax': 'off' },
    },
];
