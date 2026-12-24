import type { AxiosResponse } from 'axios';
import type { Schemas } from '@/types/api';
import api from '@/shared/utils/api';
import type { ApiFailure } from '@/shared/utils/apiResponse';

/**
 * 청크 업로드(서버 경유 멀티파트) — 백엔드 /api/v1/uploads (docs/design/upload-session-as-built.md §3.5).
 *
 * - 이 크기 이상만 청크로 보낸다. 서버는 이보다 작은 파일을 거절한다(단일 요청 POST /files 를 쓴다).
 * - 파트는 서버가 정한 계획(partSize·partCount)대로 잘라 세션당 동시 maxConcurrentParts 개 PUT 한다.
 * - 같은 파일(이름·크기·수정 시각·대상)을 다시 고르면 localStorage 에 남긴 세션으로 빠진 파트만 이어 올린다.
 *   (브라우저는 새로고침 뒤 파일을 다시 읽을 수 없으므로 사용자가 같은 파일을 다시 골라야 한다)
 * - 409(세션이 더 이상 PENDING 아님)를 받으면 재시도·취소 없이 멈춘다 — 서버가 이미 정리를 등록했다.
 * - 취소(signal abort) — complete 전이면 DELETE 로 세션을 끝낸다. complete 중이면 DELETE 가 취소 요청만 남기고, 서버가 커밋 전이면
 *   반영하지 않고 끝낸다(이미 커밋됐으면 결과를 그대로 돌려준다 — 늦은 취소). 새로고침·탭 닫기에는 보내지 않는다(이어 올리기 위해).
 * - 일시정지(pauseSignal abort)도 complete 전까지만 — 전송만 멈추고 세션·기록은 남긴다. 같은 파일·대상으로 다시 부르면 빠진 파트부터 이어 간다.
 *   서버는 마지막 활동 뒤 session-ttl(기본 1시간)이 지나면 세션을 만료시키므로, 그 뒤의 재개는 처음부터 새로 올린다.
 */
export const CHUNK_UPLOAD_THRESHOLD = 32 * 1024 * 1024;

const DEFAULT_CONCURRENCY = 4;
const PART_ATTEMPTS = 4; // 첫 시도 + 재시도 3번
// 서버가 바쁠 때(503·429)는 대기 최대 약 1분까지 — 1·2·4·8·15·15·15초(지터로 절반까지 짧아질 수 있다)
const BUSY_PART_ATTEMPTS = 8;
const RETRY_BASE_MS = 1000;
const RETRY_MAX_MS = 15000;
const COMPLETE_POLL_MS = 2000;
const COMPLETE_POLL_LIMIT = 150; // 2초 × 150 = 5분
const STORE_KEY = 'stowbase.chunkUploads';
const STORE_TTL_MS = 7 * 24 * 60 * 60 * 1000;

/** api 유틸 응답 — validateStatus 로 받은 오류도 응답 전체, 그 밖의 실패는 오류 본문·undefined */
type Reply<T> = AxiosResponse<T> | ApiFailure;
type StartBody = Schemas['ApiResponseUploadSessionCreateResponse'];
type ListBody = Schemas['ApiResponseListUploadSessionResponse'];
type SessionBody = Schemas['ApiResponseUploadSessionResponse'];
type CompleteBody = Schemas['ApiResponseUploadSessionCompleteResponse'];
export type UploadSession = Schemas['UploadSessionResponse'];

/** 올릴 위치 — accountKey: 로그인 사용자(userSeq), 이어 올리기 지문을 계정별로 나눈다 */
export type UploadTarget = {
    accountKey?: string | number | null;
    parentFolderSeq?: number | null;
    resourceSeq?: number | null;
    saveType?: 'DUPLICATE' | 'VERSION' | 'OVERWRITE' | null;
    sharedByUserSeq?: number | null;
};

export type UploadResult = { resourceSeq?: number | null; resourceName?: string | null };
export type UploadPhase = 'preparing' | 'sending' | 'completing';

export type UploadOptions = {
    signal?: AbortSignal;
    pauseSignal?: AbortSignal;
    onProgress?: (loaded: number, total: number) => void;
    onPartsSent?: () => void;
    onPhase?: (phase: UploadPhase) => void;
};

/** 서버가 정한 전송 계획 */
type Plan = {
    sessionId: string;
    partSize: number;
    partCount: number;
    concurrency: number;
    uploadedParts: number[];
};

/** 이어 올리기 기록 — 세션 ID 와 동시 파트 수만 */
type SavedSession = { sessionId: string; concurrency?: number; savedAt: number };
type Store = Partial<Record<string, SavedSession>>;

/** 업로드를 멈춘 이유 — 호출부가 상태 표시를 고른다 */
export class ChunkUploadError extends Error {
    declare status: number;
    declare errorCode: string | undefined;
    /** 서버가 준 Retry-After(ms) */
    declare retryAfterMs?: number;
    /** 세션 생성에서 거절됨 */
    declare atStart?: boolean;

    constructor(status: number, errorCode?: string, message?: string) {
        super(message || errorCode || `chunk upload failed (${status})`);
        this.status = status;
        this.errorCode = errorCode;
    }
}

const CANCELLED = Symbol('CHUNK_UPLOAD_CANCELLED');

/** uploadInChunks 가 일시정지로 멈췄을 때 돌려주는 값 */
export const UPLOAD_PAUSED = Symbol('CHUNK_UPLOAD_PAUSED');

const sleep = (ms: number, signal?: AbortSignal) =>
    new Promise<void>(resolve => {
        const timer = setTimeout(resolve, ms);
        signal?.addEventListener(
            'abort',
            () => {
                clearTimeout(timer);
                resolve();
            },
            { once: true }
        );
    });

// ------------------------------------------------------------------ 이어 올리기 저장소(세션 ID 만 — 토큰·파일 내용 없음)

const readStore = (): Store => {
    try {
        const raw = window.localStorage.getItem(STORE_KEY);
        const parsed = raw ? JSON.parse(raw) : {};
        return parsed && typeof parsed === 'object' ? parsed : {};
    } catch {
        return {};
    }
};

const writeStore = (store: Store) => {
    try {
        const now = Date.now();
        const pruned = Object.fromEntries(
            Object.entries(store).filter(([, v]) => v?.savedAt && now - v.savedAt < STORE_TTL_MS)
        );
        window.localStorage.setItem(STORE_KEY, JSON.stringify(pruned));
    } catch {
        // 저장소를 못 쓰면 이어 올리기만 안 될 뿐 업로드는 계속
    }
};

/** concurrency: 세션을 만들 때 서버가 준 동시 파트 수 — 세션 조회 응답에는 없어 이어 올릴 때 여기서 꺼낸다 */
const rememberSession = (fingerprint: string, sessionId: string, concurrency: number) => {
    const store = readStore();
    store[fingerprint] = { sessionId, concurrency, savedAt: Date.now() };
    writeStore(store);
};

/** 이 지문의 기록이 그 세션일 때만 지운다 — 같은 파일을 동시에 올리는 다른 작업의 기록을 지우지 않게 */
const forgetSession = (fingerprint: string, sessionId: string) => {
    const store = readStore();
    if (store[fingerprint]?.sessionId === sessionId) {
        delete store[fingerprint];
        writeStore(store);
    }
};

/**
 * 이 탭에서 지금 전송 중인 세션 — 같은 파일을 같은 대상에 한 번 더 올리면(진행 중 다시 추가) 그 기록을 보고 같은 세션을
 * 이어 쓰거나, 두 번째 작업만 취소해도 그 세션을 DELETE 해 첫 작업까지 실패시킨다. 쓰는 중인 세션은 건드리지 않고 새로 만든다.
 */
const activeSessionIds = new Set<string>();

/**
 * 같은 계정·같은 파일·같은 대상이면 같은 지문 — 다른 위치로 올리는 같은 파일은 다른 세션.
 * 계정(로그인 userSeq, 테넌트 간에도 유일)을 넣는 이유: PATH 모드에선 여러 테넌트·계정이 같은 origin 의 localStorage 를
 * 함께 쓰므로, 빼면 다른 계정이 남의 세션 ID 를 읽고(서버는 404) 지워 버려 원래 계정이 이어 올리지 못한다.
 */
const fingerprintOf = (file: File, target: UploadTarget): string =>
    [
        target.accountKey ?? '',
        file.name,
        file.size,
        file.lastModified,
        target.parentFolderSeq ?? '',
        target.resourceSeq ?? '',
        target.saveType ?? '',
        target.sharedByUserSeq ?? '',
    ].join('|');

// ------------------------------------------------------------------ API

/** api 헬퍼는 실패 시 서버 오류 본문({code, errorCode, message})을, 네트워크 오류·중단이면 undefined 를 돌려준다 */
const toError = (res: unknown, signal?: AbortSignal): ChunkUploadError | typeof CANCELLED => {
    if (signal?.aborted) return CANCELLED;
    if (!res) return new ChunkUploadError(0, 'NETWORK', 'network error');
    // 오류 본문(ApiExceptionResponse)은 HTTP 상태를 code 에 담는다. 본문이 JSON 이 아니면(앞단 프록시 413 HTML 등) -1
    const body = typeof res === 'object' ? (res as ErrorBody) : undefined;
    const status = body ? (body.code ?? body.status ?? -1) : -1;
    return new ChunkUploadError(status, body?.errorCode, body?.message);
};

/** 오류 본문으로 읽을 수 있는 필드 — 모양이 보장되지 않아 모두 선택 */
type ErrorBody = { code?: number; status?: number; errorCode?: string; message?: string };

/** 실제 HTTP 상태가 담긴 응답인지(validateStatus 로 받은 오류 포함) */
const hasStatus = <T>(res: Reply<T>): res is AxiosResponse<T> =>
    typeof res === 'object' && res !== null && 'status' in res && typeof res.status === 'number';

/**
 * 파트 PUT·상태 GET 용 axios validateStatus — 401 만 예외로 던져 api 유틸의 토큰 재발급·재시도를 타게 하고,
 * 나머지는 응답 전체(실제 HTTP 상태 포함)를 돌려받는다. api 유틸은 오류면 본문만 돌려주는데, 앞단 프록시가 HTML 로
 * 답하면(413·502·503·504) 상태를 알 수 없어 일시적인 5xx 를 영구 실패로 보고 이미 올린 파트까지 버리게 된다.
 */
const KEEP_HTTP_STATUS = (status: number) => status !== 401;

/** validateStatus 로 받은 응답 → 오류. 응답이 없으면 네트워크 오류(0) 또는 취소 */
function responseError(res: Reply<unknown>): ChunkUploadError;
function responseError(
    res: Reply<unknown>,
    signal: AbortSignal | undefined
): ChunkUploadError | typeof CANCELLED;
function responseError(res: Reply<unknown>, signal?: AbortSignal) {
    if (signal?.aborted) return CANCELLED;
    if (!res) return new ChunkUploadError(0, 'NETWORK', 'network error');
    // 재발급 뒤 재시도도 실패하면 api 유틸이 본문만 돌려준다 — 그때는 본문의 code 를 쓴다
    if (!hasStatus(res)) return toError(res, signal);
    const body = res.data && typeof res.data === 'object' ? (res.data as ErrorBody) : null;
    const err = new ChunkUploadError(res.status, body?.errorCode, body?.message);
    err.retryAfterMs = retryAfterMs(res);
    return err;
}

/** Retry-After(초) 헤더 → ms. 없거나 날짜 형식이면 0 */
const retryAfterMs = (res: AxiosResponse<unknown>): number => {
    const seconds = Number(res?.headers?.['retry-after']);
    return Number.isFinite(seconds) && seconds > 0 ? seconds * 1000 : 0;
};

/**
 * POST — api.PostRaw(응답 전체)에 validateStatus 를 넘겨 성공·오류 모두 실제 HTTP 상태와 본문을 받는다.
 * api.Post 는 쓰지 않는다: 성공이면 본문만, 401 재발급 뒤엔 응답 전체를 돌려줘 모양이 달라지고, 프록시 HTML 오류(502·504)의
 * 상태도 잃는다(그러면 complete 중 게이트웨이 오류를 영구 실패로 보고 기록을 지워, 다시 고르면 같은 파일이 두 번 저장된다).
 *
 * @returns {{status:number, data:any} | object | undefined} 응답 전체, 재발급 뒤 재시도까지 실패하면 오류 본문, 네트워크 오류면 undefined
 */
const post = <T>(url: string, body: unknown) =>
    api.PostRaw<T>(url, body, null, { validateStatus: KEEP_HTTP_STATUS });

/**
 * 세션 생성 — 사용자 취소로 요청을 끊지 않는다(signal 을 넘기지 않음). 서버가 세션을 만든 뒤 응답 전에 끊으면
 * ID 를 몰라 정리하지 못하므로, 응답을 받은 다음 호출부가 취소 여부를 보고 DELETE 한다.
 */
const startSession = async (file: File, target: UploadTarget): Promise<Plan> => {
    const res = await post<StartBody>('uploads', {
        sharedByUserSeq: target.sharedByUserSeq ?? undefined,
        parentFolderSeq: target.parentFolderSeq ?? undefined,
        resourceSeq: target.resourceSeq ?? undefined,
        saveType: target.saveType ?? undefined,
        fileName: file.name,
        size: file.size,
    });
    const data = hasStatus(res) && res.status === 201 ? res.data?.data : null;
    if (!data?.sessionId) {
        const err = responseError(res);
        err.atStart = true;
        throw err;
    }
    return {
        sessionId: data.sessionId,
        partSize: data.partSize ?? 0,
        partCount: data.partCount ?? 0,
        concurrency: data.maxConcurrentParts || DEFAULT_CONCURRENCY,
        uploadedParts: [],
    };
};

/**
 * 세션 상태. 없으면(404 — 남의 세션·내부 쓰기 세션 포함) null.
 * 조회 자체가 실패하면(네트워크·5xx) 던진다 — "세션이 끝났다"와 구분해야 이어 올릴 세션을 버리지 않는다.
 */
const getSession = async (
    sessionId: string,
    signal?: AbortSignal
): Promise<UploadSession | null> => {
    const res = await api.Get<SessionBody>(`uploads/${sessionId}`, {
        signal,
        validateStatus: KEEP_HTTP_STATUS,
    });
    if (hasStatus(res) && res.status === 200 && res.data?.data) return res.data.data;
    const err = responseError(res, signal);
    if (err === CANCELLED) throw CANCELLED;
    if (err.status === 404) return null;
    throw err;
};

/**
 * 남은 세션으로 이어 갈 수 있는지.
 * - PENDING 이고 이 파일과 맞으면 이어 올릴 계획
 * - COMPLETING·COMPLETED 면 { finishing: true } — complete 를 이미 보냈다(새로고침 등). 새로 올리면 같은 파일이 두 번 저장되므로 결과만 기다린다
 * - 끝났거나(FAILED·없음) 다른 파일이면 null(새로 시작). 조회 실패는 던진다
 */
const resumeSession = async (
    { sessionId, concurrency }: SavedSession,
    file: File,
    signal: AbortSignal
): Promise<Plan | { finishing: true } | null> => {
    const s = await getSession(sessionId, signal);
    if (!s || s.size !== file.size || s.fileName !== file.name) return null;
    if (s.status === 'COMPLETING' || s.status === 'COMPLETED') return { finishing: true };
    if (s.status !== 'PENDING' || !s.partSize || !s.partCount) return null;
    return {
        sessionId,
        partSize: s.partSize,
        partCount: s.partCount,
        concurrency: concurrency || DEFAULT_CONCURRENCY,
        uploadedParts: s.uploadedParts || [],
    };
};

/** 서버 오류 중 다시 보내면 될 수도 있는 것 — 네트워크 오류·5xx·429 */
const isRetryable = (err: ChunkUploadError) =>
    err.status === 0 || err.status >= 500 || err.status === 429;
/** 서버 업로드 동시 상한(503)·429 — 서버가 바쁘다는 뜻이라 더 오래 기다려 본다 */
const isBusy = (err: ChunkUploadError) => err.status === 503 || err.status === 429;

/**
 * 재시도 대기 — 지수 백오프(최대 RETRY_MAX_MS)에 지터(50~100%)를 섞고, 서버가 준 Retry-After 보다 짧지 않게.
 * 지터가 없으면 같은 순간 거절된 파트들이 같은 순간 다시 몰려 또 거절된다.
 */
const retryDelayMs = (err: ChunkUploadError, attempt: number): number => {
    const backoff = Math.min(RETRY_MAX_MS, RETRY_BASE_MS * 2 ** (attempt - 1));
    return Math.max(err.retryAfterMs || 0, Math.round(backoff * (0.5 + Math.random() * 0.5)));
};

const putPart = async (
    sessionId: string,
    partNumber: number,
    blob: Blob,
    signal: AbortSignal,
    onPartProgress: (loaded: number) => void
): Promise<void> => {
    for (let attempt = 1; ; attempt++) {
        const res = await api.Put(`uploads/${sessionId}/parts/${partNumber}`, blob, null, {
            signal,
            validateStatus: KEEP_HTTP_STATUS,
            headers: { 'Content-Type': 'application/octet-stream' },
            onUploadProgress: e => onPartProgress(e?.loaded || 0),
        });
        if (hasStatus(res) && res.status === 200) return;
        const err = responseError(res, signal);
        if (err === CANCELLED) throw CANCELLED;
        const maxAttempts = isBusy(err) ? BUSY_PART_ATTEMPTS : PART_ATTEMPTS;
        if (!isRetryable(err) || attempt >= maxAttempts) throw err;
        onPartProgress(0);
        await sleep(retryDelayMs(err, attempt), signal);
        if (signal?.aborted) throw CANCELLED;
    }
};

/** 이미 올라간 파트를 빼고 나머지를 동시 concurrency 개로 보낸다. 하나라도 재시도 불가 실패면 나머지를 멈추고 그 오류를 던진다 */
const uploadParts = async (
    file: File,
    plan: Plan,
    signal: AbortSignal,
    onProgress: UploadOptions['onProgress']
): Promise<void> => {
    const done = new Set(plan.uploadedParts);
    const pending: number[] = [];
    for (let n = 1; n <= plan.partCount; n++) {
        if (!done.has(n)) pending.push(n);
    }

    const partBytes = (n: number) => Math.min(plan.partSize, file.size - (n - 1) * plan.partSize);
    let confirmed = [...done].reduce((sum, n) => sum + partBytes(n), 0);
    const inFlight = new Map<number, number>(); // partNumber → 전송 중 바이트
    const report = () => {
        let sending = 0;
        inFlight.forEach(v => (sending += v));
        onProgress?.(Math.min(file.size, confirmed + sending), file.size);
    };
    report();

    // 한 파트가 실패하면 나머지 파트 전송도 끊는다(호출자의 signal 과 별개)
    const stop = new AbortController();
    const onAbort = () => stop.abort();
    signal?.addEventListener('abort', onAbort, { once: true });
    let failure: unknown = null;

    const worker = async () => {
        while (pending.length > 0 && !failure && !stop.signal.aborted) {
            const n = pending.shift();
            if (n === undefined) break;
            const start = (n - 1) * plan.partSize;
            const blob = file.slice(start, start + partBytes(n));
            try {
                await putPart(plan.sessionId, n, blob, stop.signal, loaded => {
                    inFlight.set(n, loaded);
                    report();
                });
                inFlight.delete(n);
                confirmed += partBytes(n);
                report();
            } catch (e) {
                inFlight.delete(n);
                if (!failure) failure = e;
                stop.abort();
            }
        }
    };

    try {
        const workers = Array.from({ length: Math.min(plan.concurrency, pending.length) }, worker);
        await Promise.all(workers);
    } finally {
        signal?.removeEventListener('abort', onAbort);
        // 멈췄으면(일시정지·취소·실패) 끊긴 파트의 전송분은 버려진다 — 서버에 확정된 양으로 진행률을 되돌린다
        if (stop.signal.aborted) {
            inFlight.clear();
            report();
        }
    }
    if (signal?.aborted) throw CANCELLED;
    if (failure) throw failure === CANCELLED ? CANCELLED : failure;
};

/** complete — 재요청해도 안전(완료된 세션은 같은 결과). 처리 중(409 UPLOAD_005)이면 상태를 읽어 끝날 때까지 기다린다 */
const completeSession = async (sessionId: string): Promise<UploadResult> => {
    for (let attempt = 1; attempt <= PART_ATTEMPTS; attempt++) {
        const res = await post<CompleteBody>(`uploads/${sessionId}/complete`, null);
        if (hasStatus(res) && res.status === 200 && res.data?.data?.resourceSeq)
            return res.data.data;
        const err = responseError(res);
        if (err.errorCode === 'UPLOAD_005') return waitForCompletion(sessionId);
        if (!isRetryable(err)) throw err;
        await sleep(RETRY_BASE_MS * 2 ** (attempt - 1));
    }
    // 응답을 못 받았지만 서버는 끝냈을 수 있다 — 상태로 확인
    return waitForCompletion(sessionId);
};

const waitForCompletion = async (sessionId: string): Promise<UploadResult> => {
    for (let i = 0; i < COMPLETE_POLL_LIMIT; i++) {
        let s: UploadSession | null;
        try {
            s = await getSession(sessionId);
        } catch (e) {
            // 일시적인 조회 실패는 다음 조회까지 기다린다
            if (!(e instanceof ChunkUploadError) || !isRetryable(e)) throw e;
            await sleep(COMPLETE_POLL_MS);
            continue;
        }
        if (s === null) throw new ChunkUploadError(404, 'UPLOAD_003', 'upload session not found');
        if (s?.status === 'COMPLETED') {
            return { resourceSeq: s.resourceSeq, resourceName: s.resourceName };
        }
        if (s?.status === 'FAILED') {
            throw new ChunkUploadError(410, 'UPLOAD_006', s.failReason ?? undefined);
        }
        await sleep(COMPLETE_POLL_MS);
    }
    throw new ChunkUploadError(0, 'NETWORK', 'complete timed out');
};

const cancelSession = (sessionId: string): void => {
    // 취소 응답은 기다리지 않는다 — 실패해도 서버 스케줄러가 만료시킨다
    api.Delete(`uploads/${sessionId}`).catch(() => {});
};

/**
 * 이어 올리지 않기로 한 세션을 정리한다 — 아직 PENDING 이면 DELETE.
 * 409·410·400(UPLOAD_009)처럼 서버가 이미 끝낸 세션은 그대로 두고, 앞단 프록시 413·권한 오류처럼 서버 세션은 살아 있는데
 * 클라이언트가 포기하는 경우만 취소한다(안 하면 만료까지 예약 용량·세션 수를 잡는다). 조회가 안 되면 스케줄러에 맡긴다.
 */
const abandonSession = async (sessionId: string): Promise<void> => {
    try {
        const s = await getSession(sessionId);
        if (s?.status === 'PENDING') cancelSession(sessionId);
    } catch {
        // 만료 스케줄러가 정리
    }
};

/** 다시 시도해도 소용없는 서버 거절(네트워크·5xx·429 가 아님) */
const isFinalRejection = (e: unknown): e is ChunkUploadError =>
    e instanceof ChunkUploadError && e.status !== 0 && !isRetryable(e);

// ------------------------------------------------------------------ 진입점

/**
 * 파일 하나를 청크로 올린다.
 *
 * @param {File} file
 * @param {{accountKey?: string|number, parentFolderSeq?: number, resourceSeq?: number, saveType?: 'DUPLICATE'|'VERSION'|'OVERWRITE', sharedByUserSeq?: number}} target
 *   accountKey: 로그인 사용자(userSeq) — 이어 올리기 지문을 계정별로 나눈다
 * @param {{signal?: AbortSignal, pauseSignal?: AbortSignal, onProgress?: (loaded:number, total:number) => void, onPartsSent?: () => void, onPhase?: (phase:'preparing'|'sending'|'completing') => void}} options
 *   pauseSignal: 일시정지 — 세션을 남기고 멈춘다(파트 전송 중까지). 둘 다 abort 되면 취소가 이긴다
 *   onPartsSent: 모든 파트 전송이 끝나 complete 를 보내기 직전 — 이 뒤로는 일시정지할 수 없고 취소만 된다
 *   onPhase: 세션 준비(생성·이어 올릴 세션 조회) → 파트 전송 → complete
 * @returns {Promise<{resourceSeq:number, resourceName:string} | null | typeof UPLOAD_PAUSED>} 취소되면 null, 일시정지면 UPLOAD_PAUSED.
 *   complete 중 취소했는데 서버가 이미 커밋했으면 결과를 돌려준다
 * @throws {ChunkUploadError}
 */
export async function uploadInChunks(
    file: File,
    target: UploadTarget,
    { signal, pauseSignal, onProgress, onPartsSent, onPhase }: UploadOptions = {}
): Promise<UploadResult | null | typeof UPLOAD_PAUSED> {
    const fingerprint = fingerprintOf(file, target);
    const claimed: string[] = [];
    const claim = (id: string) => {
        activeSessionIds.add(id);
        claimed.push(id);
    };
    // 취소·일시정지 어느 쪽이든 전송을 멈춘다. 멈춘 뒤 세션을 정리할지는 runUpload 가 isPaused 로 고른다
    const stop = new AbortController();
    const onStop = () => stop.abort();
    for (const s of [signal, pauseSignal]) {
        if (s?.aborted) stop.abort();
        else s?.addEventListener('abort', onStop, { once: true });
    }
    const isPaused = () => !!pauseSignal?.aborted && !signal?.aborted;
    try {
        return await runUpload(file, target, fingerprint, claim, {
            signal: stop.signal,
            cancelSignal: signal,
            isPaused,
            onProgress,
            onPartsSent,
            onPhase,
        });
    } finally {
        claimed.forEach(id => activeSessionIds.delete(id));
        signal?.removeEventListener('abort', onStop);
        pauseSignal?.removeEventListener('abort', onStop);
    }
}

/**
 * 일시정지해 둔 업로드를 버린다(재개하지 않고 취소) — 남은 세션을 DELETE 하고 이어 올리기 기록을 지운다.
 * 이 탭에서 전송 중인 세션은 건드리지 않는다.
 */
export function discardPausedUpload(file: File, target: UploadTarget): void {
    const fingerprint = fingerprintOf(file, target);
    const saved = readStore()[fingerprint];
    if (!saved?.sessionId || activeSessionIds.has(saved.sessionId)) return;
    cancelSession(saved.sessionId);
    forgetSession(fingerprint, saved.sessionId);
}

type RunOptions = Omit<UploadOptions, 'signal' | 'pauseSignal'> & {
    /** 취소·일시정지 어느 쪽이든 abort */
    signal: AbortSignal;
    cancelSignal: AbortSignal | undefined;
    isPaused: () => boolean;
};

async function runUpload(
    file: File,
    target: UploadTarget,
    fingerprint: string,
    claim: (id: string) => void,
    { signal, cancelSignal, isPaused, onProgress, onPartsSent, onPhase }: RunOptions
): Promise<UploadResult | null | typeof UPLOAD_PAUSED> {
    // complete 만 기다리는 세션은 sessionId 만 있다(finishingOnly)
    let plan: Plan | Pick<Plan, 'sessionId'> | null = null;
    // 이어 올리려던 세션 — 조회 도중 취소돼도(plan 이 아직 없다) 이 세션을 정리해야 한다
    let resumingId: string | null = null;
    // complete 를 이미 보낸 세션(새로고침 뒤 다시 고름) — 파트를 보내지 않고 결과만 기다린다
    let finishingOnly = false;
    const forget = () => {
        const id = plan?.sessionId ?? resumingId;
        if (id) forgetSession(fingerprint, id);
    };
    try {
        onPhase?.('preparing');
        const saved = readStore()[fingerprint];
        // 같은 탭의 다른 작업이 쓰는 중인 세션이면 이어 쓰지 않는다(그 기록도 그대로 둔다)
        if (saved?.sessionId && !activeSessionIds.has(saved.sessionId)) {
            resumingId = saved.sessionId;
            claim(resumingId); // 조회를 기다리는 동안 같은 파일의 다른 작업이 이 세션을 잡지 않게
            const resumed = await resumeSession(saved, file, signal);
            if (resumed && 'finishing' in resumed) {
                plan = { sessionId: saved.sessionId };
                finishingOnly = true;
            } else if (resumed) {
                plan = resumed;
            } else {
                forgetSession(fingerprint, saved.sessionId);
                resumingId = null;
            }
        }
        if (signal?.aborted) throw CANCELLED;
        if (!plan) {
            const started = await startSession(file, target);
            plan = started;
            claim(started.sessionId);
            // 다른 작업이 같은 지문으로 쓰는 중이면 그 기록을 덮어쓰지 않는다(이 작업은 이어 올리기 기록 없이 진행)
            const current = readStore()[fingerprint];
            if (
                !current ||
                !activeSessionIds.has(current.sessionId) ||
                current.sessionId === started.sessionId
            ) {
                rememberSession(fingerprint, started.sessionId, started.concurrency);
            }
        }
        if (signal?.aborted) throw CANCELLED;

        if (!finishingOnly && 'partCount' in plan) {
            onPhase?.('sending');
            await uploadParts(file, plan, signal, onProgress);
        }
    } catch (e) {
        // 일시정지 — 세션과 지문을 그대로 두어 다음 호출이 이어 간다
        if (e === CANCELLED && isPaused()) return UPLOAD_PAUSED;
        if (e === CANCELLED) {
            // PENDING 이 아니면(이미 complete 중·끝남) 서버가 DELETE 를 무시하고 현재 상태로 답한다
            const id = plan?.sessionId ?? resumingId;
            if (id) cancelSession(id);
            forget();
            return null;
        }
        // 다시 시도해도 안 되는 거절 — 다음엔 새로 시작하고, 서버 세션이 아직 살아 있으면 취소.
        // 네트워크·5xx(조회 실패 포함)면 이어 올릴 수 있게 세션과 지문을 남긴다
        if (isFinalRejection(e)) {
            forget();
            if (plan) await abandonSession(plan.sessionId);
        }
        throw e;
    }

    const { sessionId } = plan;
    onPhase?.('completing');
    onPartsSent?.();
    // complete 중 취소 — 요청을 끊지 않고 서버에 취소만 요청한다. 커밋 전이면 서버가 반영하지 않고 끝내(410) null 을,
    // 이미 커밋됐으면 결과를 그대로 돌려준다(늦은 취소)
    const requestCancel = () => cancelSession(sessionId);
    if (cancelSignal?.aborted) requestCancel();
    else cancelSignal?.addEventListener('abort', requestCancel, { once: true });
    try {
        const result = finishingOnly
            ? await waitForCompletion(sessionId)
            : await completeSession(sessionId);
        forget();
        return result;
    } catch (e) {
        if (isFinalRejection(e)) {
            forget();
            if (cancelSignal?.aborted) return null;
            await abandonSession(sessionId);
        }
        throw e;
    } finally {
        cancelSignal?.removeEventListener('abort', requestCancel);
    }
}

/**
 * 서버가 세션 생성에서 "단일 요청 기준 미만"(400 UPLOAD_008)으로 거절했는지 — 설치처가
 * `drive.upload.single-request-threshold` 를 CHUNK_UPLOAD_THRESHOLD 보다 크게 잡은 경우. 호출부는 단일 요청(POST /files)으로 보낸다.
 */
export const isBelowServerChunkThreshold = (e: unknown): boolean =>
    e instanceof ChunkUploadError && e.atStart === true && e.errorCode === 'UPLOAD_008';

/** 내 진행 중(PENDING) 청크 업로드 목록 */
export async function listPendingUploads(): Promise<UploadSession[] | null> {
    const res = await api.Get<ListBody>('uploads', { params: { status: 'PENDING' } });
    const body = hasStatus(res) ? res.data : undefined;
    return Array.isArray(body?.data) ? body.data : null;
}

/** 진행 중 업로드 취소 — 목록 화면용. 성공 여부를 돌려준다 */
export async function cancelPendingUpload(sessionId: string): Promise<boolean> {
    const res = await api.Delete(`uploads/${sessionId}`);
    return hasStatus(res) && res.status === 200;
}
