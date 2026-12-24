import Cookies from 'js-cookie';
import { getLanguageCode } from '@/shared/utils/api';
import { tenantCookiePath, stripTenantPrefix, getTenantSlug } from '@/shared/utils/tenantPrefix';
import { clearApiKeySession, hasApiKeySession } from '@/shared/utils/apiKeySession';
import { safeRedirectPath } from '@/shared/utils/safeRedirect';

/** 로그인 역할 — `X-Stowbase-Role` 값 */
export type Role = 'USER' | 'ADMIN' | 'SUPER_ADMIN' | 'ANONYMOUS';

/** sessionStorage 키 — 로그인 흐름 중 화면 사이에 넘기는 값(토큰 외) */
export const SESSION_KEY = {
    CHALLENGE_TYPE: 'stowbaseChallengeType',
    MFA_SETUP_TOKEN: 'stowbaseMfaSetupToken',
    MFA_VERIFY_TOKEN: 'stowbaseMfaVerifyToken',
    PASSWORD_CHANGE_REQUIRED: 'stowbasePasswordChangeRequired',
    LOGIN_REDIRECT: 'loginRedirect',
    LOGIN_SUCCESS: 'loginSuccess',
    LOGIN_SUCCESS_MESSAGE: 'loginSuccessMessage',
    OAUTH2_LOGIN_PENDING: 'oauth2LoginPending',
    SHARE_LINK_TOAST_TYPE: 'shareLinkToastType',
    SSO_LOGIN_ERROR_CODE: 'ssoLoginErrorCode',
    SSO_SIGNUP_EMAIL: 'ssoSignupEmail',
    SSO_SIGNUP_NAME: 'ssoSignupName',
    SSO_SIGNUP_TOKEN: 'ssoSignupToken',
} as const;

// 역할별 키 — 토큰은 서버가 HttpOnly 쿠키로 관리하므로 여기에는 없다
/** 역할별 쿠키 키 */
type RoleKeys = { role: string; lang: string };

const KEY: Record<Role, RoleKeys> = {
    USER: {
        role: 'stowbaseRoleType_user', // 로그인 표시 ('USER' 저장)
        lang: 'stowbaseLanguage_user',
    },
    ANONYMOUS: {
        role: 'stowbaseRoleType_anonymous',
        lang: 'stowbaseLanguage_anonymous',
    },
    ADMIN: {
        role: 'stowbaseRoleType_admin', // 'ADMIN' 저장
        lang: 'stowbaseLanguage_admin',
    },
    SUPER_ADMIN: {
        role: 'stowbaseRoleType_superadmin', // 'SUPER_ADMIN' 저장
        lang: 'stowbaseLanguage_superadmin',
    },
};

/** 역할별 실제 쿠키 키 — 테넌트 경로면 `{slug}_기존키` (SUPER_ADMIN 제외) */
function keysFor(role: Role): RoleKeys {
    const base = KEY[role];
    const slug = role === 'SUPER_ADMIN' ? null : getTenantSlug();
    if (!slug) return base;
    return { role: `${slug}_${base.role}`, lang: `${slug}_${base.lang}` };
}

/** 현재 경로 기반으로 역할 추론: /superadmin/** → SUPER_ADMIN, /admin/** → ADMIN, 그 외 → USER (PATH 모드 접두 `/{slug}` 는 뗀 뒤 판정) */
export function inferRoleFromPath(): Role {
    if (typeof window === 'undefined') return 'USER';
    const pathname = stripTenantPrefix(window.location.pathname);
    if (pathname.startsWith('/superadmin')) return 'SUPER_ADMIN';
    if (pathname.startsWith('/admin')) return 'ADMIN';
    // 공유 공개 페이지: 사용자 로그인이 없으면 익명 로그인 사용
    if (pathname.startsWith('/s/')) {
        return isLoggedIn('USER') ? 'USER' : 'ANONYMOUS';
    }
    return 'USER';
}

/** 관리자·슈퍼관리자 화면인지 — 사용자 전용 API(드라이브·용량·내 프로필 이미지)를 부르지 않는다(토큰 = 화면 역할) */
export function isAdminArea(): boolean {
    const role = inferRoleFromPath();
    return role === 'ADMIN' || role === 'SUPER_ADMIN';
}

/** role 없는 경우 경로 기반으로 선택 — 요청의 `X-Stowbase-Role` 헤더 값 */
export function normalizeRole(roleType?: string | null): Role {
    if (
        roleType === 'ADMIN' ||
        roleType === 'USER' ||
        roleType === 'SUPER_ADMIN' ||
        roleType === 'ANONYMOUS'
    )
        return roleType;
    return inferRoleFromPath();
}

/**
 * 역할별 표시·언어 쿠키 path — 서버가 내려주는 로그인 쿠키와 같은 규칙.
 *  - USER/ADMIN/ANONYMOUS: {@link tenantCookiePath} — PATH 테넌트 모드는 `/t/{slug}/`, SUBDOMAIN 모드는 '/'.
 *  - SUPER_ADMIN: 항상 '/'. 슈퍼어드민은 테넌트 소속이 아니고 화면(`/superadmin/**`)·API 가 접두 없는 루트라,
 *    접두 붙은 `/t/{slug}/superadmin/login/` 에서 로그인해도 루트 화면에서 보여야 한다.
 */
function cookiePathFor(role: Role): string {
    return role === 'SUPER_ADMIN' ? '/' : tenantCookiePath();
}

/**
 * 로그인 성공 시 - 응답 data 에서 필요한 값을 골라 역할별 로그인 표시·언어를 저장(토큰은 서버가 Set-Cookie 로 내려준다).
 * 쿠키 키는 {@link keysFor}, path 는 {@link cookiePathFor}.
 */
export function saveAuth(
    roleType: string | null | undefined,
    data: { userLanguage?: string | null } | null | undefined
): void {
    const role = normalizeRole(roleType);
    const K = keysFor(role);
    const path = cookiePathFor(role);

    if (role === 'USER') clearAuth('ANONYMOUS');

    Cookies.set(K.role, role, { path });
    if (data?.userLanguage) Cookies.set(K.lang, data.userLanguage, { path });
}

/**
 * 역할별 로그인 여부 (roleType 생략 시 현재 경로로 판단).
 * 토큰은 JS 로 읽을 수 없어 로그인 성공 때 남긴 표시로 판단하고, 실제 유효성은 서버 응답(401 → 재발급)으로 확인한다.
 * developers iframe 은 표시 대신 API Key 세션으로 판단한다.
 */
export function isLoggedIn(roleType?: string | null): boolean {
    const role = normalizeRole(roleType);
    return hasApiKeySession(role) || !!Cookies.get(keysFor(role).role);
}

/**
 * 해당 역할·현재 테넌트의 클라이언트 로그인 상태만 비움 (다른 역할·테넌트는 건드리지 않음).
 * 서버의 로그인 쿠키는 로그아웃 API 가 지운다.
 */
export function clearAuth(roleType?: string | null): void {
    const role = normalizeRole(roleType);
    const K = keysFor(role);
    const path = cookiePathFor(role);

    Cookies.remove(K.role, { path });
    Cookies.remove(K.lang, { path });
    if (hasApiKeySession(role)) clearApiKeySession();

    if (role === 'USER') {
        localStorage.removeItem('shareEnabled');
        removeMfaVerify();
        removeMfaSetup();
        removeSsoSignupSession();
        saveLoginRedirect('', { shared: true });
        removePasswordChangeRequired();
    }
}

/** developers iframe 의 API Key 세션인지 (로그아웃 메뉴 숨김 등) */
export function isApiKeyLogin(roleType?: string | null): boolean {
    return hasApiKeySession(normalizeRole(roleType));
}

/** 언어 쿠키 */
export function getLanguage(roleType?: string | null): string | null {
    const K = keysFor(normalizeRole(roleType));
    return Cookies.get(K.lang) ?? null;
}
export function setLanguage(roleType: string | null | undefined, lang: string): void {
    const role = normalizeRole(roleType);
    Cookies.set(keysFor(role).lang, lang, { path: cookiePathFor(role) });
}

/** MFA 토큰 */
/** MFA 인증 */
// 로그인 시도 결과로부터 저장
export function saveMfaVerify(token: string, type: string): void {
    sessionStorage.setItem(SESSION_KEY.MFA_VERIFY_TOKEN, token);
    sessionStorage.setItem(SESSION_KEY.CHALLENGE_TYPE, type);
}
// 로그인 중 MFA 인증 시 사용
export function getMfaVerify(): { token: string | null; type: string | null } {
    return {
        token: sessionStorage.getItem(SESSION_KEY.MFA_VERIFY_TOKEN) || null,
        type: sessionStorage.getItem(SESSION_KEY.CHALLENGE_TYPE) || null,
    };
}
// 인증 완료 후 제거
export function removeMfaVerify(): void {
    sessionStorage.removeItem(SESSION_KEY.MFA_VERIFY_TOKEN);
    sessionStorage.removeItem(SESSION_KEY.CHALLENGE_TYPE);
}

/** 로그인 중 MFA 초기 설정 - setup */
// 로그인 시도 결과로부터 저장
export function saveMfaSetup(token: string): void {
    sessionStorage.setItem(SESSION_KEY.MFA_SETUP_TOKEN, token);
}
// mfa 인증 qr uri를 가져올 때 사용
export function getMfaSetup(): string | null {
    return sessionStorage.getItem(SESSION_KEY.MFA_SETUP_TOKEN) || null;
}
// qr uri 가져온 후 제거
export function removeMfaSetup(): void {
    sessionStorage.removeItem(SESSION_KEY.MFA_SETUP_TOKEN);
}

/**
 * 로그인 뒤 돌아갈 경로 — `/login?redirect=` 값은 MFA·SSO 화면을 거치면 주소에서 사라지므로 떠나기 전에 저장한다.
 * - 탭마다 sessionStorage 에 둔다. 외부 JWT 포털은 드라이브를 새 탭으로 열 수 있어 localStorage 에도 둔다(`shared`)
 * - 읽을 때는 이 탭의 값을 먼저 본다 — 여러 탭에서 링크를 열어도 섞이지 않게
 * - 새 탭이 로그인을 마쳐도 원래 탭의 값은 지울 수 없어, 쓴 값의 저장 시각을 남겨 다시 쓰지 않는다
 * - PATH 모드 테넌트끼리는 저장소를 함께 쓰므로 키에 테넌트를 넣는다
 */
type LoginRedirect = { redirect: string; savedAt: number };
const loginRedirectKey = (): string => `${SESSION_KEY.LOGIN_REDIRECT}:${getTenantSlug() ?? ''}`;
const usedLoginRedirectKey = (): string => `${loginRedirectKey()}:used`;
/** 그만둔 로그인의 경로가 한참 뒤 다른 로그인에 쓰이지 않게 한다 — 다른 탭·다음 사용자도 읽는 값은 더 짧게 */
const LOGIN_REDIRECT_TTL_MS = 30 * 60 * 1000;
const SHARED_LOGIN_REDIRECT_TTL_MS = 10 * 60 * 1000;

/** 다른 탭에 아직 남아 있을 수 있는 동안만 기억한다 */
function usedLoginRedirects(): number[] {
    const used: number[] = JSON.parse(localStorage.getItem(usedLoginRedirectKey()) ?? '[]');
    return used.filter(savedAt => Date.now() < savedAt + LOGIN_REDIRECT_TTL_MS);
}
function readLoginRedirect(storage: Storage, ttl: number): LoginRedirect | null {
    const raw = storage.getItem(loginRedirectKey());
    if (!raw) return null;
    const saved: LoginRedirect = JSON.parse(raw);
    // savedAt 이 없는 값(이전 버전이 저장)은 비교가 거짓이라 버려진다
    const fresh = Date.now() < saved.savedAt + ttl;
    return fresh && !usedLoginRedirects().includes(saved.savedAt) ? saved : null;
}
const findLoginRedirect = (): LoginRedirect | null =>
    readLoginRedirect(sessionStorage, LOGIN_REDIRECT_TTL_MS) ??
    readLoginRedirect(localStorage, SHARED_LOGIN_REDIRECT_TTL_MS);

function writeLoginRedirect(storage: Storage, saved: LoginRedirect | null): void {
    if (saved) storage.setItem(loginRedirectKey(), JSON.stringify(saved));
    else storage.removeItem(loginRedirectKey());
}

/** 돌아갈 곳이 없으면 지운다. 있으면 앞서 그만둔 MCP 연동 대신 이 경로로 돌아간다 */
export function saveLoginRedirect(redirect: string, { shared = false } = {}): void {
    const saved = redirect ? { redirect, savedAt: Date.now() } : null;
    if (saved) removeOAuth2LoginPending();
    writeLoginRedirect(sessionStorage, saved);
    if (shared) writeLoginRedirect(localStorage, saved);
}
/** MFA 로 넘어갈 때 — 이 탭의 값으로 둔다. 공유 값은 MFA 를 그만두고 새 탭으로 다시 들어올 때 쓰도록 남긴다 */
export function keepLoginRedirect(): void {
    const saved = findLoginRedirect();
    if (saved) removeOAuth2LoginPending();
    writeLoginRedirect(sessionStorage, saved);
}
/** 로그인을 마쳤을 때 — 꺼내면서 지운다. 없거나 오래됐거나 앱 내부 경로가 아니면 '' */
export function takeLoginRedirect(): string {
    const saved = findLoginRedirect();
    writeLoginRedirect(sessionStorage, null);
    if (saved) {
        const used = [...usedLoginRedirects(), saved.savedAt];
        localStorage.setItem(usedLoginRedirectKey(), JSON.stringify(used));
    }
    // 다른 탭이 새로 저장한 공유 값은 남긴다
    if (!readLoginRedirect(localStorage, SHARED_LOGIN_REDIRECT_TTL_MS)) {
        writeLoginRedirect(localStorage, null);
    }
    return safeRedirectPath(saved?.redirect);
}

/** 로그인 성공 토스트 세션 */
const loginSuccessMessages: Record<string, string> = {
    ko: '로그인 성공',
    en: 'Logged in successfully.',
    es: 'Inicio de sesión correcto.',
};

export function setLoginSuccessSession(userLanguage: string | null | undefined): void {
    const lang = userLanguage === 'auto' ? getLanguageCode() : userLanguage;
    sessionStorage.setItem(SESSION_KEY.LOGIN_SUCCESS, '1');
    sessionStorage.setItem(
        SESSION_KEY.LOGIN_SUCCESS_MESSAGE,
        loginSuccessMessages[lang ?? ''] ?? loginSuccessMessages.en
    );
}

/** 초기 비밀번호 변경 유도 세션 */
export function savePasswordChangeRequired(): void {
    sessionStorage.setItem(SESSION_KEY.PASSWORD_CHANGE_REQUIRED, '');
}
export function getPasswordChangeRequired(): boolean {
    return sessionStorage.getItem(SESSION_KEY.PASSWORD_CHANGE_REQUIRED) !== null;
}
export function removePasswordChangeRequired(): void {
    sessionStorage.removeItem(SESSION_KEY.PASSWORD_CHANGE_REQUIRED);
}

/** MCP OAuth 연동 로그인 진행 세션 — oauth2-login 페이지가 SSO(IdP 왕복) 시작 전에 저장,
 *  /sso/callback이 로그인 성공 시 홈 대신 oauth2-login으로 복귀시키는 근거. 앞서 그만둔 로그인의 복귀 경로는 버린다 */
export function saveOAuth2LoginPending(): void {
    saveLoginRedirect('');
    sessionStorage.setItem(SESSION_KEY.OAUTH2_LOGIN_PENDING, '1');
}
export function getOAuth2LoginPending(): boolean {
    return sessionStorage.getItem(SESSION_KEY.OAUTH2_LOGIN_PENDING) !== null;
}
export function removeOAuth2LoginPending(): void {
    sessionStorage.removeItem(SESSION_KEY.OAUTH2_LOGIN_PENDING);
}

/** SSO 로그인 에러 세션 */
export function saveSsoLoginError(errorCode: string | null | undefined): void {
    sessionStorage.setItem(SESSION_KEY.SSO_LOGIN_ERROR_CODE, errorCode ?? '');
}
export function getSsoLoginError(): string | null {
    return sessionStorage.getItem(SESSION_KEY.SSO_LOGIN_ERROR_CODE);
}
export function removeSsoLoginError(): void {
    sessionStorage.removeItem(SESSION_KEY.SSO_LOGIN_ERROR_CODE);
}

/** 공유링크 접근 토스트 세션 (이동 전 저장 후, 도착한 페이지에서 표시) */
export function saveShareLinkToast(type: string | null | undefined): void {
    sessionStorage.setItem(SESSION_KEY.SHARE_LINK_TOAST_TYPE, type ?? '');
}
export function getShareLinkToast(): string | null {
    return sessionStorage.getItem(SESSION_KEY.SHARE_LINK_TOAST_TYPE);
}
export function removeShareLinkToast(): void {
    sessionStorage.removeItem(SESSION_KEY.SHARE_LINK_TOAST_TYPE);
}

/** SSO 회원가입 세션 */
export function saveSsoSignupSession({
    token,
    email,
    name,
}: {
    token?: string | null;
    email?: string | null;
    name?: string | null;
}): void {
    sessionStorage.setItem(SESSION_KEY.SSO_SIGNUP_TOKEN, token ?? '');
    sessionStorage.setItem(SESSION_KEY.SSO_SIGNUP_EMAIL, email ?? '');
    sessionStorage.setItem(SESSION_KEY.SSO_SIGNUP_NAME, name ?? '');
}
export function getSsoSignupSession(): {
    token: string | null;
    email: string | null;
    name: string | null;
} {
    return {
        token: sessionStorage.getItem(SESSION_KEY.SSO_SIGNUP_TOKEN) || null,
        email: sessionStorage.getItem(SESSION_KEY.SSO_SIGNUP_EMAIL) || null,
        name: sessionStorage.getItem(SESSION_KEY.SSO_SIGNUP_NAME) || null,
    };
}
export function removeSsoSignupSession(): void {
    sessionStorage.removeItem(SESSION_KEY.SSO_SIGNUP_TOKEN);
    sessionStorage.removeItem(SESSION_KEY.SSO_SIGNUP_EMAIL);
    sessionStorage.removeItem(SESSION_KEY.SSO_SIGNUP_NAME);
}
