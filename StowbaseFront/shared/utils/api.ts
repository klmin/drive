import axios from 'axios';
import type { AxiosError, AxiosRequestConfig, AxiosResponse } from 'axios';
import { clearAuth, inferRoleFromPath, isLoggedIn, normalizeRole } from '@/shared/utils/authTokens';
import { clearApiKeySession, getApiKeySession } from '@/shared/utils/apiKeySession';
import { ROUTES } from '@/shared/constants/routes';
import { resolveLocale } from '@/shared/utils/localeUtils';
import { tenantHref, stripTenantPrefix, isTenantError } from '@/shared/utils/tenantPrefix';
import { withRedirect } from '@/shared/utils/safeRedirect';
import type { Role } from '@/shared/utils/authTokens';
import type { ApiError, ApiFailure } from '@/shared/utils/apiResponse';
import { APP_EVENT } from '@/shared/constants/events';

export type { ApiError, ApiFailure } from '@/shared/utils/apiResponse';

export type { Role } from '@/shared/utils/authTokens';

/** 이전 호출 형태(token, config)의 토큰 자리 — 쓰지 않는다 */
type Token = string | null;

/** 성공은 axios 응답, 실패는 {@link ApiFailure} */
type Result<T> = Promise<AxiosResponse<T> | ApiFailure>;

/** `*Form` 의 필드 — null·undefined 는 빼고, Blob 이 아니면 문자열로 싣는다 */
type FormFields = Record<string, unknown>;

// API 응답 인터셉터
// 모든 API 응답 시 'api-response' 이벤트를 발행해 공유 상태 최신화.
// config 요청은 제외 (무한 루프 방지)
// ClientConfigProvider 해당 이벤트를 구독해 공유 상태를 갱신함.
axios.interceptors.response.use(res => {
    if (!res.config.url?.includes('config')) {
        window.dispatchEvent(new Event(APP_EVENT.API_RESPONSE));
    }
    return res;
});

let baseURL: string | undefined = '';
let domain: string | undefined = '';

export const setAppConfig = (appConfig: { apiUrl?: string | null; domain?: string }) => {
    if (appConfig.apiUrl !== undefined) {
        baseURL = appConfig.apiUrl?.replace(/\/$/, ''); // 끝에 / 있으면 제거
        domain = appConfig.domain;
    }
};

export const getBaseURL = (): string => baseURL || '';
export const getDomain = (): string => domain || '';

/**
 * navigator.language에서 언어 코드 반환.
 * Stowbase API 요청의 Accept-Language 헤더에 사용.
 */
export const getLanguageCode = (): string => {
    if (typeof navigator !== 'undefined' && typeof navigator.language === 'string') {
        return navigator.language;
    }
    return 'en';
};

/** 서버가 어느 역할의 로그인 쿠키를 읽을지 정하는 헤더 */
const ROLE_HEADER = 'X-Stowbase-Role';

/**
 * 공통 config — 로그인 토큰은 브라우저가 HttpOnly 쿠키로 싣고, 쓸 역할은 `X-Stowbase-Role` 로 알린다.
 * - config.__roleType 으로 역할 지정('USER'|'ADMIN'|'SUPER_ADMIN'|'ANONYMOUS'), 없으면 현재 경로 기준
 * - 첫 인자 자리는 이전 호출 형태(token, config) 호환용이며 토큰은 쓰지 않는다
 * - developers iframe 은 쿠키 대신 `Authorization: Bearer <API Key>` (developers BE 로 가므로 쿠키를 싣지 않음)
 */
export const getAuthConfig = (
    tokenOrConfig?: Token | AxiosRequestConfig,
    maybeConfig?: AxiosRequestConfig
): AxiosRequestConfig => {
    const config =
        (typeof tokenOrConfig === 'string' || tokenOrConfig === null
            ? maybeConfig
            : tokenOrConfig) || {};
    const apiKeySession = getApiKeySession();

    const headers = {
        'Accept-Language': resolveLocale(getLanguageCode()),
        [ROLE_HEADER]: normalizeRole(config.__roleType),
        ...(apiKeySession ? { Authorization: `Bearer ${apiKeySession.apiKey}` } : {}),
        ...(config.headers || {}),
    };

    return { ...config, headers, withCredentials: !apiKeySession };
};

const reissuing: Partial<Record<Role, Promise<boolean>>> = {};

/** refresh 쿠키로 재발급 — 같은 역할의 재발급은 한 번만 보내고 동시에 401 난 요청들이 결과를 함께 기다린다 */
const reissue = (role: Role): Promise<boolean> => {
    let pending = reissuing[role];
    if (!pending) {
        pending = reissuing[role] = axios
            .post<{ code?: number }>(
                `${getBaseURL()}/token/reissue`,
                null,
                getAuthConfig({ __roleType: role })
            )
            .then(res => res?.data?.code === 200)
            .catch(() => false)
            .finally(() => {
                delete reissuing[role];
            });
    }
    return pending;
};

/**
 * 실패 처리 — 로그인·오류 화면 이동(끝나지 않는 Promise), 재발급 후 재시도(axios 응답), 로그인 화면 오류는 reject,
 * 그 밖에는 오류 본문(`isCsv` 면 axios 오류 그대로)
 */
function handleAuthError<T>(err: unknown, isCsv?: false): Result<T>;
function handleAuthError<T>(
    err: unknown,
    isCsv: boolean
): Promise<AxiosResponse<T> | ApiFailure | AxiosError>;
async function handleAuthError<T>(err: unknown, isCsv = false): Promise<unknown> {
    const e = axios.isAxiosError<ApiError & { status?: number }>(err) ? err : undefined;
    // 스트림으로 청한 요청은 오류 본문도 스트림으로 온다 — 아래 판정이 읽을 수 있게 JSON 으로 바꾼다
    if (e?.response && (e.response.data as unknown) instanceof ReadableStream) {
        e.response.data = await new Response(e.response.data as unknown as ReadableStream)
            .json()
            .catch(() => undefined);
    }
    const status = e?.response?.data?.status || e?.response?.status; // 401, 403, 428 등
    const errorCode = e?.response?.data?.errorCode;
    const code = e?.response?.data?.code || 0; // 428

    // 요청 때 넣은 role 정보 있으면 그걸 우선 사용
    const role = e?.config?.__roleType || inferRoleFromPath();
    const isAdmin = role === 'ADMIN';
    const loginPageByRole =
        role === 'SUPER_ADMIN'
            ? ROUTES.SUPERADMIN_LOGIN
            : isAdmin
              ? ROUTES.ADMIN_LOGIN
              : ROUTES.LOGIN;
    // trailingSlash 빌드에서 pathname이 '/login/' 형태로 오므로 끝 슬래시 제거 후 비교 (PATH 모드 접두 `/{slug}` 도 뗀다)
    const pathname = stripTenantPrefix(window.location.pathname).replace(/\/+$/, '') || '/';
    // 공유 링크를 열다가 세션이 끝난 것을 알게 되면 로그인한 뒤 그 링크로 돌아온다
    const loginRoute = withRedirect(
        loginPageByRole,
        role === 'USER' && pathname === ROUTES.SHARE_LINK ? pathname + window.location.search : ''
    );
    const isLoginPage =
        pathname === ROUTES.ADMIN_LOGIN ||
        pathname === ROUTES.SUPERADMIN_LOGIN ||
        pathname === ROUTES.LOGIN ||
        pathname === ROUTES.OAUTH2_LOGIN; // MCP OAuth 연동 로그인 — 428 등 로그인 에러를 페이지 catch로 전달해야 MFA 분기가 동작
    const isMfaPage = pathname.startsWith(ROUTES.MFA);
    const isJwtAUthPage = pathname.startsWith(ROUTES.SSO_JWT);
    const isErrorPage = pathname.startsWith(ROUTES.ERROR_PAGE);

    // console.log('API error:', { status, errorCode, code, url: e?.config?.url });

    // 테넌트 경로 누락 또는 없는 테넌트 - 에러 페이지 이동
    // clearAuth 하지 않음, 에러 페이지는 루프 방지·슈퍼관리자는 테넌트 미소속이라 이동하지 않음
    if (!isErrorPage && role !== 'SUPER_ADMIN' && isTenantError(errorCode)) {
        // eslint-disable-next-line no-restricted-syntax -- 테넌트 판별 실패라 접두 없는 루트 오류 페이지로 보낸다
        window.location.replace(ROUTES.ERROR_PAGE_TENANT);
        return new Promise(() => {});
    }

    // developers iframe 의 API Key 가 유효하지 않음 - 재발급이 없으므로 진입 화면에서 키를 다시 받는다
    // 진입 화면의 요청이면 그 화면이 실패를 표시
    if (status === 401 && getApiKeySession()) {
        if (pathname === ROUTES.LOGIN_API_KEY || pathname === ROUTES.ADMIN_LOGIN_API_KEY) {
            return e?.response?.data;
        }
        clearApiKeySession();
        window.location.replace(
            tenantHref(isAdmin ? ROUTES.ADMIN_LOGIN_API_KEY : ROUTES.LOGIN_API_KEY)
        );
        return new Promise(() => {});
    }

    // 토큰 없음, 만료, 유효하지 않음
    if (status === 401 && errorCode === 'AUTH_002') {
        const originalRequest = e?.config;
        const isProbe = !!originalRequest?.__probe;
        // 로그인 표시가 있거나 표시 없이 확인하는 요청이면 재발급 후 한 번만 재시도
        if (
            !isLoginPage &&
            (isProbe || isLoggedIn(role)) &&
            originalRequest &&
            !originalRequest._retry
        ) {
            if (await reissue(role)) {
                originalRequest._retry = true;
                // 재시도 실패도 최초 요청과 같은 규칙으로 처리
                try {
                    return await axios<T>(originalRequest);
                } catch (retryErr) {
                    return await handleAuthError(retryErr, isCsv);
                }
            }
        }

        // 표시 없이 확인하는 요청은 호출부(가드)가 로그인 화면으로 보낸다
        if (isProbe) return e?.response?.data;

        clearAuth(role);
        window.location.replace(tenantHref(loginRoute));
        // 페이지 이동 후 호출부 코드가 실행되지 않도록 promise를 영원히 pending 상태로
        return new Promise(() => {});

        // 관리자 권한 필요
    } else if (status === 403 && errorCode === 'AUTH_007') {
        clearAuth(role);
        window.location.replace(tenantHref(loginRoute));
        return new Promise(() => {});
    }

    // 차단된 국가나 IP에서의 접근 - 에러 페이지 이동
    else if (
        !isLoginPage &&
        status === 403 &&
        (errorCode === 'ACCESS_001' || errorCode === 'ACCESS_005')
    ) {
        clearAuth(role);
        window.location.replace(tenantHref(ROUTES.ERROR_PAGE_ACCESS));
        return null;
    }

    // 차단된 국가나 IP에서 로그인 시도한 경우 토스트 표시를 위해 에러 내려줌
    else if (
        isLoginPage &&
        status === 403 &&
        (errorCode === 'ACCESS_001' || errorCode === 'ACCESS_005')
    ) {
        sessionStorage.setItem('accessError', errorCode);
        return Promise.reject(err);
    }

    // 권한 없는 다른 테넌트 유저의 접근
    // ex) 공유 링크를 통한 접근, A 테넌트로 로그인한 상태에서 B 테넌트 페이지 접속 시도
    else if (status === 403 && errorCode === 'REQUEST_006') {
        clearAuth(role);
        window.location.replace(tenantHref(ROUTES.ERROR_PAGE_SHARE));
        return new Promise(() => {});
    }

    // 로그인 실패 - 아이디 또는 비밀번호 오류 - 로그인 페이지에서 토스트 표시
    else if (isLoginPage && status === 401 && errorCode === 'AUTH_006') {
        return Promise.reject(err);
    }

    // 로그인 잡김 경고 - 로그인 페이지에서 토스트 표시
    else if (isLoginPage && status === 401 && errorCode === 'AUTH_014') {
        return Promise.reject(err);
    }

    // 로그인 5회 실패로 계정 잠긴 경우 - 로그인 페이지에서 토스트 표시
    else if (isLoginPage && status === 403 && errorCode === 'AUTH_008') {
        return Promise.reject(err);
    }

    // MFA 인증 필요
    else if (code === 428 && (isLoginPage || isJwtAUthPage)) {
        return Promise.reject(err);
    }

    // MFA 인증 실패 ex) 토큰 만료, 잘못된 인증 코드
    else if (isMfaPage && (status === 401 || status === 400)) {
        return Promise.reject(err);
    }

    // JWT 로그인 실패
    else if (isJwtAUthPage) {
        // jwt 오류 발생 (jwt 유저와 드라이브에 로그인된 유저 불일치 등)
        return Promise.reject(err);
    }

    return isCsv ? err : e?.response?.data;
}

const toFormData = (data: FormFields): FormData => {
    const formData = new FormData();
    Object.entries(data).forEach(([key, value]) => {
        if (value !== undefined && value !== null) {
            formData.append(key, value instanceof Blob ? value : String(value));
        }
    });
    return formData;
};

const multipartConfig = (token: Token | undefined, config: AxiosRequestConfig) =>
    getAuthConfig(token, {
        ...config,
        headers: {
            ...(config.headers || {}),
            'Content-Type': 'multipart/form-data',
        },
    });

const api = {
    getBaseURL: (): string => {
        return getBaseURL();
    },

    getProfileImage: (userSeq?: number | string | null): string => {
        if (!userSeq) return '';
        return getBaseURL() + '/users/' + userSeq + '/profile-image';
    },

    getFaviconImage: (): string => getDomain() + `/branding/images/favicon`,
    getSymbolLogoImage: (): string => getDomain() + `/branding/images/logo-icon`,
    getBasicLogoImage: (): string => getDomain() + `/branding/images/logo-image`,
    getEmailLogoImage: (): string => getDomain() + `/branding/images/email-logo`,

    Get: async <T = unknown>(
        url: string,
        data: AxiosRequestConfig = {},
        token: Token = null,
        config: AxiosRequestConfig = {}
    ): Result<T> => {
        try {
            const res = await axios.get<T>(`${getBaseURL()}/${url}`, {
                ...getAuthConfig(token, config),
                ...data,
            });
            return res;
        } catch (err) {
            return await handleAuthError<T>(err);
        }
    },

    /** 성공은 본문 — 단 재발급 후 재시도한 요청은 axios 응답이 온다(`body()` 로 맞춘다) */
    Post: async <T = unknown>(
        url: string,
        data?: unknown,
        token: Token = null,
        config: AxiosRequestConfig = {}
    ): Promise<T | AxiosResponse<T> | ApiFailure> => {
        try {
            const res = await axios.post<T>(
                `${getBaseURL()}/${url}`,
                data,
                getAuthConfig(token, config) ? getAuthConfig(token, config) : {}
            );
            return res.data;
        } catch (err) {
            return await handleAuthError<T>(err);
        }
    },

    /** 본문을 오는 대로 읽을 POST(SSE) — 성공은 `data` 가 스트림인 axios 응답. 실패·재발급은 다른 메서드와 같다 */
    PostStream: async (url: string, data?: unknown): Result<ReadableStream<Uint8Array>> => {
        try {
            return await axios.post<ReadableStream<Uint8Array>>(
                `${getBaseURL()}/${url}`,
                data,
                getAuthConfig({
                    adapter: 'fetch', // XHR 은 다 받은 뒤에야 본문을 준다
                    responseType: 'stream',
                    headers: { Accept: 'text/event-stream' },
                })
            );
        } catch (err) {
            return await handleAuthError<ReadableStream<Uint8Array>>(err);
        }
    },

    PostRaw: async <T = unknown>(
        url: string,
        data?: unknown,
        token: Token = null,
        config: AxiosRequestConfig = {}
    ): Result<T> => {
        try {
            const res = await axios.post<T>(
                `${getBaseURL()}/${url}`,
                data,
                getAuthConfig(token, config)
            );
            return res;
        } catch (err) {
            console.error(err);
            return await handleAuthError<T>(err);
        }
    },

    Put: async <T = unknown>(
        url: string,
        data?: unknown,
        token: Token = null,
        config: AxiosRequestConfig = {}
    ): Result<T> => {
        try {
            const res = await axios.put<T>(
                `${getBaseURL()}/${url}`,
                data,
                getAuthConfig(token, config)
            );
            return res;
        } catch (err) {
            return await handleAuthError<T>(err);
        }
    },

    Delete: async <T = unknown>(
        url: string,
        data?: AxiosRequestConfig,
        token: Token = null,
        config: AxiosRequestConfig = {}
    ): Result<T> => {
        try {
            const res = await axios.delete<T>(`${getBaseURL()}/${url}`, {
                ...getAuthConfig(token, config),
                ...data,
            });
            return res;
        } catch (err) {
            return await handleAuthError<T>(err);
        }
    },
    Patch: async <T = unknown>(
        url: string,
        data?: unknown,
        token: Token = null,
        config: AxiosRequestConfig = {}
    ): Result<T> => {
        try {
            const res = await axios.patch<T>(
                `${getBaseURL()}/${url}`,
                data,
                getAuthConfig(token, config)
            );
            return res;
        } catch (err) {
            return await handleAuthError<T>(err);
        }
    },
    // csv 파일 전송 -> 일괄 사용자 등록 실패 결과 파일 응답
    PostForm: async <T = unknown>(
        url: string,
        data: FormFields = {},
        token: Token = null,
        config: AxiosRequestConfig = {},
        isCsv = false
    ): Promise<AxiosResponse<T> | ApiFailure | AxiosError> => {
        try {
            const formData = toFormData(data);
            const cfg = multipartConfig(token, config);

            const res = await axios.post<T>(`${getBaseURL()}/${url}`, formData, cfg);

            return res;
        } catch (err) {
            return await handleAuthError<T>(err, isCsv);
        }
    },
    PatchForm: async <T = unknown>(
        url: string,
        data: FormFields = {},
        token?: Token,
        config: AxiosRequestConfig = {}
    ): Result<T> => {
        try {
            const formData = toFormData(data);
            const cfg = multipartConfig(token, config);

            const res = await axios.patch<T>(`${getBaseURL()}/${url}`, formData, cfg);

            return res;
        } catch (err) {
            return await handleAuthError<T>(err);
        }
    },
    PutForm: async <T = unknown>(
        url: string,
        data: FormFields = {},
        token?: Token,
        config: AxiosRequestConfig = {}
    ): Result<T> => {
        try {
            const formData = toFormData(data);
            const cfg = multipartConfig(token, config);

            const res = await axios.put<T>(`${getBaseURL()}/${url}`, formData, cfg);

            return res;
        } catch (err) {
            return await handleAuthError<T>(err);
        }
    },
};

export default api;
