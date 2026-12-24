import type { AxiosResponse } from 'axios';

/**
 * 실패 응답 본문(`ApiExceptionResponse`) — OpenAPI 에 오류 스키마가 없어 손으로 정의한다.
 * `shared/utils/api` 는 실패 때 이 본문을 돌려준다(예외를 던지지 않는다).
 */
export type ApiError = {
    result: false;
    code: number;
    errorCode?: string;
    message?: string;
    errors?: unknown;
};

/**
 * `shared/utils/api` 의 실패 값: 오류 본문, `null`(접근 차단 화면으로 이동), `undefined`(응답 없음 — 네트워크 오류 등).
 * 로그인 화면 등으로 이동할 때는 끝나지 않는 Promise 라 값이 오지 않는다.
 *
 * 주의: 실패 때 응답 본문을 가리지 않고 돌려주므로 `ApiError` 모양이 아닌 값도 온다(프록시 502 의 HTML,
 * Spring 기본 오류 `{ timestamp, status, … }`, blob 요청의 Blob). `isApiError` 가 false 라도 성공이라고 단정하지 말고
 * 필드는 `?.` 로 읽는다. 실패 값 정규화는 반환 모양 통일 PR 에서 한다.
 */
export type ApiFailure = ApiError | null | undefined;

/** 성공 본문(`{ result: true, … }`)과 실패 값을 가른다 */
export const isApiError = (value: unknown): value is ApiError =>
    typeof value === 'object' && value !== null && 'result' in value && value.result === false;

/** axios 응답인지 — 응답에만 있는 키(status·headers·config)로 본다. 본문의 `data` 와 헷갈리지 않는다 */
export const isAxiosResponse = (value: unknown): value is AxiosResponse =>
    typeof value === 'object' &&
    value !== null &&
    'status' in value &&
    'headers' in value &&
    'config' in value;

/**
 * 성공은 axios 응답(`Get`·`Put`·`Delete`…, 재발급 후 재시도한 `Post`) 또는 본문(`Post`), 실패는 오류 본문이 온다 — 본문으로 맞춘다.
 * 봉투(`{ result, code, data, … }`)를 주는 `/api/v1` 엔드포인트용.
 */
export function body<T>(res: AxiosResponse<T> | T | ApiFailure): T | ApiFailure {
    return isAxiosResponse(res) ? (res.data as T) : (res as T | ApiFailure);
}

/** 실패 값의 오류 코드(`errorCode`) — `isApiError` 와 달리 `result` 없이 온 본문에서도 읽는다. 없으면 undefined */
export const errorCodeOf = (value: unknown): string | undefined =>
    typeof value === 'object' &&
    value !== null &&
    'errorCode' in value &&
    typeof value.errorCode === 'string'
        ? value.errorCode
        : undefined;
