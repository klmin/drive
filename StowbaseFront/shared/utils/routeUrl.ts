import type { Query } from '@/shared/utils/queryString';

export type UrlObject = { pathname?: string; query?: Record<string, unknown>; hash?: string };
export type Url = string | UrlObject;

export function parseQuery(search: string): Query {
    const query: Query = {};
    for (const [key, value] of new URLSearchParams(search)) {
        const prev = query[key];
        query[key] = prev === undefined ? value : [prev, value].flat();
    }
    return query;
}

export function stringifyQuery(query: Record<string, unknown> = {}): string {
    const params = new URLSearchParams();
    for (const [key, value] of Object.entries(query)) {
        for (const item of Array.isArray(value) ? value : [value])
            params.append(key, toParam(item));
    }
    return params.toString();
}

// 값이 없거나 객체면 빈 값으로 둔다(이름은 주소에 남는다)
function toParam(value: unknown): string {
    if (typeof value === 'string' || typeof value === 'boolean') return String(value);
    return typeof value === 'number' && !Number.isNaN(value) ? String(value) : '';
}

/**
 * 이동할 주소를 절대 URL 로 만든다. 같은 사이트의 화면 경로는 끝 슬래시를 맞춘다
 * (정적 파일이 `drive/index.html` 이라 새로고침해도 그대로 열린다).
 */
export function resolveUrl(url: Url, current: URL): URL {
    const target = new URL(typeof url === 'string' ? url : format(url, current), current);
    if (!/^https?:$/.test(target.protocol))
        throw new TypeError(`이동할 수 없는 주소: ${target.protocol}`);
    if (target.origin === current.origin && !/\.[^/]+$|\/$/.test(target.pathname))
        target.pathname += '/';
    return target;
}

function format({ pathname, query, hash = '' }: UrlObject, current: URL): string {
    const search = stringifyQuery(query);
    return (pathname ?? current.pathname) + (search && `?${search}`) + hash;
}
