import type { ComponentType } from 'react';
import { clearReload } from '@/shared/utils/reloadOnce';

type PageModule = { default: ComponentType };

/** 배포가 바뀌어 옛 화면 파일을 못 받은 경우 — 새로 읽으면 풀린다 */
export class PageLoadError extends Error {}

export const NOT_FOUND = '/404';

const modules = import.meta.glob<PageModule>('../../pages/**/*.tsx');

/** 화면 경로(끝 슬래시 없음) → 화면 파일. `pages/drive/index.tsx` 가 `/drive` 다 */
export const PAGES = new Map(
    Object.entries(modules).map(([file, load]) => [toRoutePath(file), load] as const)
);

function toRoutePath(file: string): string {
    return file.replace(/^\.\.\/\.\.\/pages/, '').replace(/(\/index)?\.tsx$/, '') || '/';
}

/** 주소의 pathname 에 해당하는 화면 경로. 없는 화면이면 `/404` */
export function matchPage(pathname: string): string {
    const path = pathname.replace(/\/+$/, '') || '/';
    return PAGES.has(path) ? path : NOT_FOUND;
}

export async function loadPage(path: string): Promise<{ Component: ComponentType }> {
    const load = PAGES.get(path);
    try {
        const { default: Component } = await load!();
        clearReload();
        return { Component };
    } catch (cause) {
        throw new PageLoadError(path, { cause });
    }
}
