import { dirname } from 'node:path';
import { fileURLToPath } from 'node:url';
import react from '@vitejs/plugin-react';
import { defineConfig } from 'vite';
import type { Plugin, Rolldown } from 'vite';

/**
 * 화면마다 `{경로}/index.html`(없는 화면은 `404.html`)을 만든다 — nginx·백엔드가 주소를 정적 파일로 찾는다.
 * 그 화면이 쓰는 파일을 미리 받게 적어, 화면 코드가 앱 코드 다음 차례로 밀리지 않게 한다.
 */
function routeHtml(): Plugin {
    return {
        name: 'drive:route-html',
        apply: 'build',
        enforce: 'post',
        generateBundle: {
            order: 'post',
            handler(_, bundle) {
                const index = bundle['index.html'];
                if (index?.type !== 'asset') return this.error('index.html 이 없다');

                for (const chunk of Object.values(bundle)) {
                    const page =
                        chunk.type === 'chunk' &&
                        chunk.isDynamicEntry &&
                        chunk.facadeModuleId?.match(/\/pages\/(.+)\.tsx$/)?.[1];
                    if (!page || page === 'index') continue;
                    this.emitFile({
                        type: 'asset',
                        fileName: `${page}.html`,
                        source: withPreload(String(index.source), chunk as Rolldown.OutputChunk),
                    });
                }
            },
        },
    };
}

function withPreload(html: string, chunk: Rolldown.OutputChunk): string {
    const links = [chunk.fileName, ...chunk.imports]
        .filter(file => !html.includes(file))
        .map(file => `<link rel="modulepreload" crossorigin href="/${file}">`);
    return html.replace('</head>', `${links.join('')}</head>`);
}

export default defineConfig({
    plugins: [react(), routeHtml()],
    resolve: { alias: { '@': dirname(fileURLToPath(import.meta.url)) } },
    server: {
        host: '0.0.0.0',
        port: 3000,
        strictPort: true,
        // 테넌트 서브도메인·Caddy 도메인·개발 PC IP 로도 연다
        allowedHosts: true,
    },
    build: {
        outDir: 'out',
        // nginx·백엔드가 이 경로를 1년 캐시한다(파일 이름에 해시가 있다)
        assetsDir: '_next/static',
        target: ['chrome64', 'edge79', 'firefox67', 'opera51', 'safari12'],
        rolldownOptions: { output: { minify: { compress: { dropConsole: true } } } },
    },
});
