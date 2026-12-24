// node --test 용 모듈 로더 — '@/x' 를 StowbaseFront 소스(x.ts → x.js → x/index.*)로 잇고, 테스트가 넘긴 mocks 로 바꿔 끼운다.
// 쓰는 법: register('./support/hooks.mjs', import.meta.url, { data: { mocks: { '@/shared/utils/api': <가짜 모듈 URL> } } })
// .ts 는 Node 타입 제거(22.18+ 기본)로 읽는다 — .tsx·tsconfig paths 는 지원하지 않으므로 테스트가 닿는 모듈은 .ts, import 는 '@/' 로만
import { existsSync } from 'node:fs';

const FRONT_ROOT = new URL('../../../', import.meta.url);
const CANDIDATES = ['.ts', '.js', '/index.ts', '/index.js'];
const FORMATS = { '.ts': 'module-typescript', '.js': 'module' };

let mocks = {};

export function initialize(data) {
    // Node 타입 제거가 없으면 .ts 에서 ERR_UNKNOWN_MODULE_FORMAT 로 알아보기 어렵게 실패한다 — 먼저 이유를 말한다
    if (!process.features.typescript) {
        throw new Error(
            `테스트는 Node 22.18+ 가 필요하다(.ts 타입 제거). 지금 ${process.version} — StowbaseFront/.nvmrc 참고`
        );
    }
    mocks = data?.mocks ?? {};
}

export async function resolve(spec, ctx, next) {
    if (mocks[spec]) return { url: mocks[spec], shortCircuit: true };
    if (!spec.startsWith('@/')) return next(spec, ctx);
    for (const suffix of CANDIDATES) {
        const url = new URL(spec.slice(2) + suffix, FRONT_ROOT);
        if (existsSync(url)) return { url: url.href, shortCircuit: true };
    }
    throw new Error(`모듈을 찾을 수 없음: ${spec} (${CANDIDATES.join(', ')})`);
}

export async function load(url, ctx, next) {
    // 소스는 package.json type 지정 없이 ESM 문법 — 확장자로 형식을 정해 준다
    const format = url.startsWith(FRONT_ROOT.href) && FORMATS[url.slice(url.lastIndexOf('.'))];
    if (format && !url.includes('/node_modules/')) {
        const r = await next(url, { ...ctx, format });
        return { ...r, format, shortCircuit: true };
    }
    return next(url, ctx);
}
