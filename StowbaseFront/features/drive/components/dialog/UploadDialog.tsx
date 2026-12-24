import { useEffect, useMemo, useState, useRef } from 'react';
import type { MouseEvent, ReactElement } from 'react';
import { useTranslations } from 'use-intl';
import api from '@/shared/utils/api';
import { useSnackbarContext } from '@/shared/provider/SnackbarProvider';
import { useRouter } from '@/shared/hooks/useRouter';
import { Box, Collapse, List, ListItemText, Paper, Stack, Typography } from '@mui/material';
import Image from '@/shared/components/Image';
import { getFileByFileType, getFileExtension } from '@/shared/constants/FILES';
import palette from '@/shared/theme/palette';
import checkExists from '@/features/drive/utils/checkExists';
import { useDialog } from '@/shared/provider/DialogProvider';
import { registerRecent } from '@/features/drive/apis/recentApi';
import StyledButton from '@/shared/components/button/StyledButton';
import { useUser } from '@/shared/context/UserContext';
import { v4 as uuidv4 } from 'uuid';
import { useDrivePreview } from '@/features/drive/hooks/useDrivePreview';
import { BaseTooltip } from '@/shared/components/tooltip/BaseTooltip';
import {
    CHUNK_UPLOAD_THRESHOLD,
    ChunkUploadError,
    discardPausedUpload,
    isBelowServerChunkThreshold,
    listPendingUploads,
    UPLOAD_PAUSED,
    uploadInChunks,
} from '@/features/drive/utils/chunkUpload';
import type {
    UploadOptions,
    UploadPhase,
    UploadResult,
    UploadTarget,
} from '@/features/drive/utils/chunkUpload';
import { body, errorCodeOf, isApiError } from '@/shared/utils/apiResponse';
import type { Schemas } from '@/types/api';
import type { Translate } from '@/types/i18n';

type Seq = number | string | null | undefined;
type QueryValue = string | string[] | undefined;
type SaveType = 'version';

/** 올릴 항목 — 파일 선택은 파일만, 폴더 선택은 폴더 아래 파일까지 트리로 온다(AuthLayout) */
type UploadNodeBase = { name: string; pfs?: Seq };
export type UploadNode = UploadNodeBase &
    ({ type: 'file'; file: File } | { type: 'folder'; file?: null; children?: UploadNode[] });
/** 다이얼로그 안에서 쓰는 트리 — 노드마다 id, 자식은 늘 배열 */
type UploadTreeNode = UploadNodeBase & { id: string; children: UploadTreeNode[] } & (
        | { type: 'file'; file: File }
        | { type: 'folder'; file?: null }
    );

/** 업로드를 시작한 화면 — 목록 위치로 이동할 때와 멈춘 업로드를 다시 보낼 때 쓴다 */
type Origin = {
    currentSs: string | undefined;
    url: 'shared' | 'drive';
    query: Record<string, string>;
};

/** 업로드 목록 한 줄(폴더·파일) */
type UploadRow = {
    id: string;
    rootId: string;
    path: string;
    name: string;
    type: UploadNode['type'];
    status: UploadStatus;
    /** 올린 결과 resourceSeq */
    pfs?: Seq;
    parent?: Seq;
    url?: Origin['url'];
    query?: Origin['query'];
    progress?: number;
    phase?: UploadPhase;
    cancelling?: boolean;
};
/** 화면에 그리는 줄 — 폴더 업로드는 대표 한 줄로 묶는다 */
type DisplayRow = UploadRow & {
    isGroup?: boolean;
    totalFileCount?: number;
    successFileCount?: number;
    canCancel?: boolean;
};
/** 취소·일시정지한 파일을 다시 보낼 때 쓰는 정보 */
type StoppedEntry = Origin & {
    node: UploadTreeNode;
    parentPfs: Seq;
    existingResourceSeq?: number | null;
    saveType?: SaveType | null;
};

/** 업로드 한 건의 결과 — 단일 요청(PostForm 응답·오류 본문)과 청크(sendChunked)를 같은 모양으로 읽는다 */
type UploadReply =
    | {
          status?: number;
          code?: number | string;
          errorCode?: string;
          data?: { data?: UploadResult | null };
      }
    | null
    | undefined;

/** 쿼리 값 하나 — pfs·ss 는 한 번만 온다 */
const single = (value: QueryValue): string | undefined => (Array.isArray(value) ? value[0] : value);
/** 폴더·리소스 번호 — 쿼리에서 온 문자열도 숫자로 */
const toSeq = (value: Seq): number | undefined =>
    value == null || value === '' ? undefined : Number(value);

// 컴포넌트 내부에 두면 매 렌더마다 새 Symbol이 생성되어
// 비동기 흐름에서 "e === STOP" 비교가 실패할 수 있음 → 컴포넌트 외부로 이동
const STOP = Symbol('STOP_UPLOAD');

// 단일 요청 업로드(POST /files) 재시도 — 서버가 업로드 동시 상한을 넘으면 본문을 읽기 전에 503(+ 연결 끊김)으로 거절한다.
// 청크 파트(chunkUpload.js)와 같이 1·2·4초 간격으로 3번 더 보낸다.
// 응답 없이 연결이 끊긴 경우는 본문을 다 보내기 전일 때만 재시도한다 — 다 보낸 뒤라면 서버가 이미 저장했을 수 있어 다시 보내면 파일이 둘이 된다.
const SINGLE_UPLOAD_ATTEMPTS = 4;
const SINGLE_UPLOAD_RETRY_BASE_MS = 1000;
const isBusyUploadResponse = (
    res: UploadReply,
    signal: AbortSignal | undefined,
    bodyFullySent: () => boolean
) =>
    !signal?.aborted &&
    (res?.code === 503 || res?.code === 429 || (res === undefined && !bodyFullySent()));
const postSingleUploadWithRetry = async (
    send: () => Promise<UploadReply>,
    signal: AbortSignal | undefined,
    bodyFullySent: () => boolean
): Promise<UploadReply> => {
    let res = await send();
    for (
        let attempt = 1;
        attempt < SINGLE_UPLOAD_ATTEMPTS && isBusyUploadResponse(res, signal, bodyFullySent);
        attempt++
    ) {
        // 지터(50~100%) — 같은 순간 거절된 업로드들이 같은 순간 다시 몰리지 않게. 서버 Retry-After(1초)보다는 길다
        const backoff = SINGLE_UPLOAD_RETRY_BASE_MS * 2 ** (attempt - 1);
        await new Promise(resolve =>
            setTimeout(resolve, Math.max(1000, Math.round(backoff * (0.5 + Math.random() * 0.5))))
        );
        // 기다리는 동안 취소 — 이전 오류 응답(503 등)을 돌려주면 호출부가 취소가 아니라 실패로 처리한다.
        // undefined 를 돌려줘 호출부의 기존 취소 경로(!res)를 타게 한다
        if (signal?.aborted) return undefined;
        res = await send();
    }
    return res;
};

const UPLOAD_STATUS = {
    WAITING: '대기',
    UPLOADING: '진행중',
    DONE: '완료',
    FAILED: '실패',
    CANCELLED: '취소',
    USER_CANCELLED: '업로드취소',
    PAUSED: '일시정지',
    CAPACITY_LIMIT_EXCEEDED: '용량제한초과',
} as const;
type UploadStatus = (typeof UPLOAD_STATUS)[keyof typeof UPLOAD_STATUS];

const addUniqueIdsToTree = (nodes: UploadNode[]): UploadTreeNode[] => {
    return nodes.map(node => ({
        ...node,
        id: uuidv4(),
        children: node.type === 'folder' && node.children ? addUniqueIdsToTree(node.children) : [],
    }));
};

const flattenTree = (
    nodes: UploadTreeNode[],
    parentPath = '',
    rootId: string | null = null
): UploadRow[] => {
    let list: UploadRow[] = [];
    for (const node of nodes) {
        const currentPath = parentPath ? `${parentPath}/${node.name}` : node.name;
        const currentRootId = rootId || node.id; // 최상위 폴더의 id를 rootId로 설정

        list.push({
            id: node.id,
            rootId: currentRootId,
            path: currentPath,
            name: node.name,
            type: node.type,
            status: UPLOAD_STATUS.WAITING,
        });
        if (node.children && node.children.length > 0) {
            list = list.concat(flattenTree(node.children, currentPath, currentRootId));
        }
    }
    return list;
};

/**
 * 폴더 노드의 하위 파일 수를 재귀적으로 집계
 *
 * 사용자가 중복 폴더 업로드를 거부할 때, 해당 폴더 하위 파일 수만큼
 * onUploadComplete를 호출하여 completedUploads 카운터를 보정하는 데 사용
 *
 * (폴더 자체는 totalFilesToUpload에 포함되지 않으므로
 *  하위 파일 수만큼만 카운터를 올려야 함)
 */
const countFilesInSubtree = (node: UploadTreeNode): number => {
    if (node.type === 'file') return 1;
    return node.children.reduce((sum, child) => sum + countFilesInSubtree(child), 0);
};

/**
 * 큰 파일(CHUNK_UPLOAD_THRESHOLD 이상)을 청크 API 로 보내고, 결과를 단일 요청(api.PostForm)과 같은 모양으로 돌려준다
 * — 호출부의 상태 분기(201·QUOTA_003·SYSTEM_CONFIG_007·!res)를 그대로 쓰기 위해.
 *
 * - 성공: { status: 201, data: { data: { resourceSeq, resourceName } } }
 * - 서버 거절: { status, errorCode }
 * - 취소·네트워크 실패: undefined (호출부가 cancelMapRef 로 둘을 구분)
 * - 일시정지: UPLOAD_PAUSED (세션·올린 파트를 남겨 두고 멈춤 — 다시 보내면 빠진 파트만 이어서 올린다)
 * - 서버의 단일 요청 기준이 더 커서 청크 세션을 거절: USE_SINGLE_REQUEST (호출부가 POST /files 로 보낸다)
 */
const USE_SINGLE_REQUEST = Symbol('USE_SINGLE_REQUEST');

/** 청크 API 의 saveType 값 */
const CHUNK_SAVE_TYPE = { version: 'VERSION' } as const satisfies Record<
    SaveType,
    UploadTarget['saveType']
>;

type ChunkTargetInput = {
    accountKey?: number | null;
    parentPfs: Seq;
    currentSs?: string;
    existingResourceSeq?: number | null;
    saveType?: SaveType | null;
};

/** 청크 업로드 대상 — 이어 올리기 지문에 들어가므로 일시정지·재개·취소가 모두 같은 함수로 만든다 */
const toChunkTarget = ({
    accountKey,
    parentPfs,
    currentSs,
    existingResourceSeq,
    saveType,
}: ChunkTargetInput): UploadTarget => ({
    accountKey,
    parentFolderSeq: toSeq(parentPfs),
    resourceSeq: existingResourceSeq ?? undefined,
    saveType: existingResourceSeq && saveType ? CHUNK_SAVE_TYPE[saveType] : undefined,
    sharedByUserSeq: currentSs ? Number(currentSs) : undefined,
});

async function sendChunked(
    file: File,
    {
        signal,
        pauseSignal,
        onProgress,
        onSent,
        onPhase,
        ...target
    }: ChunkTargetInput & Omit<UploadOptions, 'onPartsSent'> & { onSent: () => void }
): Promise<UploadReply | typeof UPLOAD_PAUSED | typeof USE_SINGLE_REQUEST> {
    try {
        const result = await uploadInChunks(file, toChunkTarget(target), {
            signal,
            pauseSignal,
            onProgress,
            onPartsSent: onSent,
            onPhase,
        });
        if (result === UPLOAD_PAUSED) return UPLOAD_PAUSED;
        if (!result) return undefined;
        return { status: 201, data: { data: result } };
    } catch (e) {
        if (isBelowServerChunkThreshold(e)) return USE_SINGLE_REQUEST;
        if (e instanceof ChunkUploadError && e.status) {
            return { status: e.status, errorCode: e.errorCode };
        }
        return undefined;
    }
}

// 동시 업로드 요청 개수 제한
type Limiter = { run: <T>(fn: () => Promise<T>) => Promise<T>; clearQueue: () => void };

function createLimiter(limit: number): Limiter {
    let active = 0; // 현재 실행 중인 작업 수
    const queue: Array<() => Promise<void>> = []; // 대기 중인 작업 큐

    // 큐에서 다음 작업 꺼내서 실행 (실행 중인 작업 수가 limit 미만일 때)
    const runNext = () => {
        if (active >= limit) return;
        const job = queue.shift();
        if (!job) return; // 대기 중인 작업 없음 → 종료

        active++;
        job()
            // 개별 작업 실패 시 전체 흐름을 막지 않도록 무시
            .catch(() => {})
            .finally(() => {
                active--;
                runNext(); // 다음 작업 실행
            });
    };

    // 작업을 큐에 등록하고 실행 시도
    const run = <T,>(fn: () => Promise<T>) =>
        new Promise<T>((resolve, reject) => {
            queue.push(async () => {
                try {
                    const res = await fn();
                    resolve(res);
                } catch (e) {
                    reject(e);
                }
            });
            runNext();
        });

    // 큐 비움 (이미 실행 중인 작업에는 영향 없음)
    const clearQueue = () => {
        queue.length = 0;
    };

    return { run, clearQueue };
}

/** 청크 업로드 단계 — 준비 중 / 전송 % / 일시정지 % / 마무리 중 / 취소하는 중. 단일 요청 업로드는 단계가 없어 표시하지 않는다 */
function ChunkPhaseLabel({ item, t }: { item: UploadRow; t: Translate }) {
    const { status, phase, progress, cancelling } = item;
    let text: string | null = null;
    let tooltip = '';
    if (status === UPLOAD_STATUS.PAUSED && progress != null) {
        text = `${progress}%`;
        tooltip = t('uploadProgressDialog.paused');
    } else if (status === UPLOAD_STATUS.WAITING && phase === 'preparing') {
        text = t('uploadProgressDialog.preparing');
    } else if (status === UPLOAD_STATUS.WAITING && phase === 'sending') {
        text = `${progress ?? 0}%`;
    } else if (status === UPLOAD_STATUS.UPLOADING && phase === 'completing') {
        text = cancelling
            ? t('uploadProgressDialog.cancelling')
            : t('uploadProgressDialog.completing');
    }
    if (!text) return null;
    return (
        <BaseTooltip title={tooltip}>
            <Typography noWrap variant={'body7'} color={'text_60'}>
                {text}
            </Typography>
        </BaseTooltip>
    );
}

type UploadStatusIconProps = {
    item: DisplayRow;
    isHovered: boolean;
    /** 요청 본문을 다 보냈다 — 취소할 수 없다 */
    isSentLocked?: boolean;
    onGoToLocation: () => void;
    onCancel: () => void;
    onCancelFolder: () => void;
    onRetry: () => void;
    onRetryFolder: () => void;
    onPause: () => void;
    onCancelPaused: () => void;
    t: Translate;
};

function UploadStatusIcon({
    item,
    isHovered,
    isSentLocked,
    onGoToLocation,
    onCancel,
    onCancelFolder,
    onRetry,
    onRetryFolder,
    onPause,
    onCancelPaused,
    t,
}: UploadStatusIconProps): ReactElement {
    const { status, isGroup, canCancel } = item;

    const stopAndCall = (e: MouseEvent, fn: () => void) => {
        e.preventDefault();
        e.stopPropagation();
        fn();
    };

    const iconButton = (title: string, src: string, onClick: () => void) => (
        <BaseTooltip title={title}>
            <Box
                sx={{ p: 0, cursor: 'pointer', height: 20 }}
                onClick={e => stopAndCall(e, onClick)}
            >
                <Image src={src} alt={title} width={20} height={20} />
            </Box>
        </BaseTooltip>
    );

    if (isHovered && status === UPLOAD_STATUS.DONE) {
        return (
            <BaseTooltip title={t('uploadProgressDialog.goToUploadLocation')}>
                <Box sx={{ height: 20 }} onClick={e => stopAndCall(e, onGoToLocation)}>
                    <Image
                        src={'/common/icon-ic-folder-outline.svg'}
                        alt={'folder'}
                        width={20}
                        height={20}
                    />
                </Box>
            </BaseTooltip>
        );
    }

    if (status === UPLOAD_STATUS.DONE) {
        return (
            <Box sx={{ height: 20 }}>
                <Image
                    src={'/upload/icon-ic-upload-confirm.svg'}
                    alt={'confirm'}
                    width={20}
                    height={20}
                />
            </Box>
        );
    }

    if (status === UPLOAD_STATUS.UPLOADING) {
        if (isGroup && canCancel) {
            // 취소 가능한 파일 있음 → 취소 버튼 표시
            return (
                <BaseTooltip title={t('uploadProgressDialog.cancel')}>
                    <Box
                        sx={{ p: 0, cursor: 'pointer', height: 20 }}
                        onClick={e => stopAndCall(e, onCancelFolder)}
                    >
                        <Image
                            src={'/upload/icon-ic-upload-stoppable.svg'}
                            alt={'confirm'}
                            width={20}
                            height={20}
                        />
                    </Box>
                </BaseTooltip>
            );
        }
        // 청크 업로드 마무리(complete) 중 — 서버가 반영하기 전이면 취소할 수 있다(일시정지는 안 됨)
        if (!isGroup && item.phase === 'completing' && !item.cancelling) {
            return iconButton(
                t('uploadProgressDialog.cancel'),
                '/upload/icon-ic-upload-stoppable.svg',
                onCancel
            );
        }
        // 모든 파일이 이미 서버로 전송됨(또는 취소 요청 중) → 취소 불가, 진행 중 표시
        return (
            <BaseTooltip
                title={
                    item.cancelling
                        ? t('uploadProgressDialog.cancelling')
                        : t('uploadProgressDialog.uploading')
                }
            >
                <Box sx={{ height: 20 }}>
                    <Image
                        src={'/upload/icon-ic-upload-unstoppable.svg'}
                        alt={'confirm'}
                        width={20}
                        height={20}
                    />
                </Box>
            </BaseTooltip>
        );
    }

    if (status === UPLOAD_STATUS.WAITING) {
        if (isGroup) {
            // 폴더 대기 중 - 취소 버튼 표시
            return (
                <BaseTooltip title={t('uploadProgressDialog.cancel')}>
                    <Box
                        sx={{ p: 0, cursor: 'pointer', height: 20 }}
                        onClick={e => stopAndCall(e, onCancelFolder)}
                    >
                        <Image
                            src={'/upload/icon-ic-upload-stoppable.svg'}
                            alt={'confirm'}
                            width={20}
                            height={20}
                        />
                    </Box>
                </BaseTooltip>
            );
        }
        if (isSentLocked) {
            return (
                <BaseTooltip title={t('uploadProgressDialog.uploading')}>
                    <Box sx={{ height: 20 }}>
                        <Image
                            src={'/upload/icon-ic-upload-unstoppable.svg'}
                            alt={'confirm'}
                            width={20}
                            height={20}
                        />
                    </Box>
                </BaseTooltip>
            );
        }
        // 청크 업로드는 파트 전송 중에만 일시정지할 수 있다(세션 준비 중에는 취소만)
        if (item.phase === 'sending') {
            return (
                <Stack direction={'row'} gap={1}>
                    {iconButton(
                        t('uploadProgressDialog.pause'),
                        '/upload/icon-ic-upload-pause.svg',
                        onPause
                    )}
                    {iconButton(
                        t('uploadProgressDialog.cancel'),
                        '/upload/icon-ic-upload-stoppable.svg',
                        onCancel
                    )}
                </Stack>
            );
        }
        // completedUploads는 withUploadWrapper.finally에서 올라가므로
        // 여기서 올리면 중복될 수 있어 올리지 않음
        return (
            <BaseTooltip title={t('uploadProgressDialog.cancel')}>
                <Box
                    sx={{ p: 0, cursor: 'pointer', height: 20 }}
                    onClick={e => stopAndCall(e, onCancel)}
                >
                    <Image
                        src={'/upload/icon-ic-upload-stoppable.svg'}
                        alt={'confirm'}
                        width={20}
                        height={20}
                    />
                </Box>
            </BaseTooltip>
        );
    }

    if (status === UPLOAD_STATUS.PAUSED) {
        // 재개 = 같은 세션으로 빠진 파트만 / 취소 = 세션까지 지우고 '업로드취소'(다시 올리면 처음부터)
        return (
            <Stack direction={'row'} gap={1}>
                {iconButton(
                    t('uploadProgressDialog.resume'),
                    '/upload/icon-ic-upload-resume.svg',
                    onRetry
                )}
                {iconButton(
                    t('uploadProgressDialog.cancel'),
                    '/upload/icon-ic-upload-stoppable.svg',
                    onCancelPaused
                )}
            </Stack>
        );
    }

    if (status === UPLOAD_STATUS.USER_CANCELLED) {
        // 폴더: 취소된 파일들 재업로드 / 개별 파일: 재업로드
        return (
            <BaseTooltip title={t('uploadProgressDialog.restart')}>
                <Box
                    sx={{ p: 0, cursor: 'pointer', height: 20 }}
                    onClick={e => stopAndCall(e, isGroup ? onRetryFolder : onRetry)}
                >
                    <Image
                        src={'/upload/icon-ic-upload-resume.svg'}
                        alt={'confirm'}
                        width={20}
                        height={20}
                    />
                </Box>
            </BaseTooltip>
        );
    }

    if (status === UPLOAD_STATUS.CAPACITY_LIMIT_EXCEEDED) {
        return (
            <BaseTooltip title={t('user.fileList.tooltip.quotaExceeded')}>
                <Box sx={{ p: 0, height: 20 }}>
                    <Image
                        src={'/upload/icon-ic-upload-error.svg'}
                        alt={'error'}
                        width={20}
                        height={20}
                    />
                </Box>
            </BaseTooltip>
        );
    }

    // FAILED 또는 그 외 상태
    return (
        <BaseTooltip title={t('uploadProgressDialog.uploadFailedRetry')}>
            <Box sx={{ p: 0, height: 20 }}>
                <Image
                    src={'/upload/icon-ic-upload-error.svg'}
                    alt={'error'}
                    width={20}
                    height={20}
                />
            </Box>
        </BaseTooltip>
    );
}

type UploadDialogProps = {
    open: boolean;
    onClose: () => void;
    /** 이번에 올릴 항목 — 다이얼로그가 열려 있으면 DialogProvider 가 새 배치로 바꿔 넣는다 */
    uploadItems?: UploadNode[];
    /** 업로드가 끝나면 목록을 다시 읽는다 */
    reload: (force?: boolean) => void;
};

export default function UploadDialog({ open, onClose, uploadItems, reload }: UploadDialogProps) {
    const LIMIT = 3;
    const limiterRef = useRef<Limiter | null>(null);
    /** 제한기는 마운트 effect 가 마운트마다 새로 만든다. 그보다 먼저 불리면 null 로 죽지 않게 여기서 만든다(실제로는 늘 await 뒤에 불려 그런 순서는 없다) */
    const runLimited = <T,>(fn: () => Promise<T>) =>
        (limiterRef.current ??= createLimiter(LIMIT)).run(fn);

    const t = useTranslations();
    const user = useUser();
    const { showSnackbar } = useSnackbarContext();
    const router = useRouter();
    const { openDialog } = useDialog();
    const initialUploadRef = useRef(router.query.pfs);

    const [collOpen, setCollOpen] = useState(true);
    const [uploadList, setUploadList] = useState<UploadRow[]>([]);
    const [hover, setHover] = useState<number | null>(null);
    const [updateSuccess, setUpdateSuccess] = useState(false);

    // totalFilesToUpload: 연속 업로드 시 덮어쓰지 않고 누적
    // completedUploads: 리셋 없이 누적 (handleClose 시 둘 다 초기화)
    const totalFilesToUpload = useRef(0);
    const [completedUploads, setCompletedUploads] = useState(0);

    const cancelMapRef = useRef(new Map<string, boolean>()); // id -> true (큐 대기 중 취소)
    const controllerMapRef = useRef(new Map<string, AbortController>()); // id -> AbortController
    const pauseControllerMapRef = useRef(new Map<string, AbortController>()); // id -> AbortController (청크 업로드 일시정지)
    const sentLockRef = useRef(new Map<string, boolean>()); // id -> true (request body 전송 완료 → 취소 불가)
    // id -> { node, parentPfs, existingResourceSeq, saveType } (취소·일시정지된 파일 재업로드용)
    const stoppedNodeMapRef = useRef(new Map<string, StoppedEntry>());
    // QUOTA_003 발생 시 true로 설정 → 이후 대기 중인 파일들이 checkExists/업로드를 시도하지 않고 즉시 실패 처리
    const quotaExceededRef = useRef(false);
    // 용량 부족 때 "진행 중 업로드" 안내는 배치당 한 번만
    const pendingNoticeShownRef = useRef(false);

    /**
     * 용량 부족(QUOTA_003) 안내. 사용량 막대는 확정값만 보여 주므로, 진행 중 업로드가 공간을 잡고 있으면
     * 막대에는 여유가 있어 보여도 거절된다 — 그때 내가 취소할 수 있는 진행 중 업로드가 있으면 목록을 띄운다(설계 규칙 12).
     * 내 사용량(users/quota 의 uploadingByte)으로 판단하지 않는다 — 공유 폴더에 올릴 때 용량 검사 대상은 폴더 주인이라,
     * 내 uploadingByte 가 0 이어도 내가 그 폴더에 올리던 세션이 주인의 공간을 잡고 있을 수 있다.
     */
    const notifyQuotaExceeded = async () => {
        showSnackbar(t('upload.fail.quotaExceeded'), 'error');
        if (pendingNoticeShownRef.current) return;
        pendingNoticeShownRef.current = true;
        const sessions = await listPendingUploads();
        if (sessions && sessions.length > 0) {
            openDialog('pendingUploads', { sessions });
        }
    };

    /** 업로드 세션 오류 코드(UPLOAD_*)별 안내 — 처리했으면 true */
    const notifyChunkFailure = (res: UploadReply) => {
        if (res?.errorCode === 'UPLOAD_002') {
            showSnackbar(t('upload.fail.sessionLimit'), 'error');
            return true;
        }
        if (res?.errorCode === 'UPLOAD_001' || res?.errorCode === 'UPLOAD_006') {
            showSnackbar(t('upload.fail.expired'), 'error');
            return true;
        }
        // 매직바이트 검사 — 내용이 확장자와 다르거나 실행 파일(단일 요청·청크 공통)
        if (res?.errorCode === 'UPLOAD_010') {
            showSnackbar(t('upload.fail.contentMismatch'), 'error');
            return true;
        }
        return false;
    };

    // 진행률(%) — 정수 단위로 바뀔 때만 상태 갱신(파트 전송 이벤트마다 목록 전체를 다시 그리지 않게)
    const progressRef = useRef(new Map<string, number>());
    const updateProgress = (id: string, loaded: number, total: number) => {
        const percent = total > 0 ? Math.floor((loaded / total) * 100) : 0;
        if (progressRef.current.get(id) === percent) return;
        progressRef.current.set(id, percent);
        setUploadList(prev =>
            prev.map(item => (item.id === id ? { ...item, progress: percent } : item))
        );
    };

    const updateStatus = (
        id: string,
        pfs: Seq,
        status: UploadStatus,
        parent?: Seq,
        url?: Origin['url'],
        query?: Origin['query'],
        uploadName?: string | null
    ) => {
        setUploadList(prev => {
            const list = Array.isArray(prev) ? prev : [];
            return list.map(item =>
                item.id === id
                    ? {
                          ...item,
                          pfs,
                          status,
                          parent,
                          url,
                          query,
                          ...(uploadName ? { name: uploadName } : {}),
                      }
                    : item
            );
        });
    };

    const updateItem = (id: string, patch: Partial<UploadRow>) => {
        setUploadList(prev => prev.map(item => (item.id === id ? { ...item, ...patch } : item)));
    };

    /** 사용자 취소가 끝났다 — 다시 올리면 처음부터이므로 진행률·단계도 지운다 */
    const markUserCancelled = (id: string) => {
        progressRef.current.delete(id);
        updateItem(id, {
            status: UPLOAD_STATUS.USER_CANCELLED,
            phase: undefined,
            cancelling: false,
            progress: undefined,
        });
    };

    /** 마무리 중 취소했는데 서버가 이미 반영했다 — 완료로 두고 알린다 */
    const noteLateCancel = (id: string) => {
        if (!cancelMapRef.current.get(id)) return;
        cancelMapRef.current.delete(id);
        showSnackbar(t('uploadProgressDialog.cancelTooLate'), 'warning');
    };

    const removeItemFromList = (idToRemove: string) => {
        setUploadList(prevList => {
            const itemToRemove = prevList.find(i => i.id === idToRemove);
            if (!itemToRemove) {
                return prevList;
            }

            if (itemToRemove.type === 'folder') {
                // 같은 rootId를 가진 모든 아이템 제거 (폴더 + 하위 파일)
                return prevList.filter(item => item.rootId !== itemToRemove.rootId);
            } else {
                // 파일은 자기 자신만 제거
                return prevList.filter(item => item.id !== idToRemove);
            }
        });
    };

    // STOP 신호 수신 시 남은 대기/진행중 아이템을 일괄 취소 상태로 변경
    const cancelRemainingUploads = () => {
        setUploadList(prev =>
            prev.map(item => {
                if (
                    item.status === UPLOAD_STATUS.UPLOADING ||
                    item.status === UPLOAD_STATUS.WAITING
                ) {
                    return { ...item, status: UPLOAD_STATUS.CANCELLED };
                }
                return item;
            })
        );
    };

    // 모든 ref 및 카운터 초기화
    // 닫힌 후에는 재전송 경로가 없으므로 stoppedNodeMapRef를 포함해 전부 정리
    const handleClose = () => {
        cancelMapRef.current.clear();
        controllerMapRef.current.clear();
        pauseControllerMapRef.current.clear();
        sentLockRef.current.clear();
        stoppedNodeMapRef.current.clear();
        quotaExceededRef.current = false;
        pendingNoticeShownRef.current = false;
        progressRef.current.clear();
        totalFilesToUpload.current = 0;
        setCompletedUploads(0);
        setUploadList([]);
        onClose();
    };

    useEffect(() => {
        const processUploads = async () => {
            if (uploadItems && uploadItems.length > 0) {
                // 새 배치가 시작될 때 quota 플래그 리셋
                // 이전 배치에서 QUOTA_003이 발생했더라도 새로 올리는 파일은 업로드를 시도해야 함
                quotaExceededRef.current = false;
                pendingNoticeShownRef.current = false;

                const itemsWithIds = addUniqueIdsToTree(uploadItems);
                const flatListForUi = flattenTree(itemsWithIds);
                initialUploadRef.current = router.query.pfs;

                const newFileCount = flatListForUi.filter(item => item.type === 'file').length;

                // 누적 방식으로 변경
                // 이전 배치를 덮어쓰면 completedUploads와 불일치가 발생해
                // updateSuccess가 너무 일찍 또는 영원히 발동 안 되는 문제가 생김
                totalFilesToUpload.current += newFileCount;
                // completedUploads는 리셋하지 않음 - handleClose 시 초기화

                setUploadList(prevList => [...prevList, ...flatListForUi]);

                // 파일이 없는 배치(폴더만)는 카운터 완료 조건 없이 즉시 성공 처리
                if (newFileCount === 0) {
                    setUpdateSuccess(true);
                }

                const rootPfs = single(router.query.pfs) || null;
                try {
                    await uploadNodeRecursive(itemsWithIds, rootPfs, '', () => {
                        setCompletedUploads(prev => prev + 1);
                    });
                } catch (e) {
                    if (e === STOP) {
                        stopAllQueuedJobs();
                        cancelRemainingUploads();
                        setUpdateSuccess(true);
                    } else {
                        throw e;
                    }
                }
            }
        };

        processUploads();
    }, [uploadItems]);

    // 파일 카운터 기반 완료 감지
    useEffect(() => {
        if (totalFilesToUpload.current > 0 && completedUploads === totalFilesToUpload.current) {
            setUpdateSuccess(true);
        }
    }, [completedUploads]);

    // 업로드 완료 시 파일 목록 갱신
    useEffect(() => {
        if (!updateSuccess) return;
        setUpdateSuccess(false);
        if (initialUploadRef.current === router.query.pfs) {
            reload(true);
            window.postMessage('quota_reload', '*');
        }
    }, [updateSuccess, router.query.pfs]);

    useEffect(() => {
        limiterRef.current = createLimiter(LIMIT);
        return () => {
            limiterRef.current?.clearQueue();
        };
    }, []);

    const stopAllQueuedJobs = () => {
        limiterRef.current?.clearQueue(); // 아직 시작 안 한 작업만 제거
    };

    /**
     * 취소된 파일 재업로드
     *
     * stoppedNodeMapRef에 저장된 파일(노드 + 부모 폴더 정보)을 꺼내
     * 다시 limiter 큐에 등록함
     *
     * completedUploads는 최초 취소 시 이미 증가했으므로 여기서 다시 증가시키지 않음
     * 재시도 완료 후 setUpdateSuccess(true)를 직접 호출해 파일 목록을 갱신함
     */
    const retryUpload = async (item: UploadRow) => {
        const entry = stoppedNodeMapRef.current.get(item.id);
        const file = entry?.node.file;

        if (!entry || !file) {
            // stoppedNodeMapRef에 없는 경우 = 파일이 아직 limiter 큐 또는 checkExists 단계에 있음
            // 취소 플래그만 제거 -> limiter 잡이 실행될 때 자동으로 업로드 재개됨
            if (cancelMapRef.current.has(item.id)) {
                cancelMapRef.current.delete(item.id);
                updateStatus(
                    item.id,
                    undefined,
                    UPLOAD_STATUS.WAITING,
                    undefined,
                    item.url,
                    item.query
                );
            }
            return;
        }

        const {
            node,
            parentPfs,
            existingResourceSeq = null,
            saveType = null,
            currentSs,
            url,
            query,
        } = entry;

        // 상태 및 플래그 초기화
        cancelMapRef.current.delete(node.id);
        sentLockRef.current.set(node.id, false);
        stoppedNodeMapRef.current.delete(node.id);
        updateStatus(node.id, undefined, UPLOAD_STATUS.WAITING, undefined, url, query);
        // 일시정지에서 재개하면 올린 만큼부터 이어 가므로 진행률을 둔다. 취소 후 다시 올리기는 처음부터
        if (item.status !== UPLOAD_STATUS.PAUSED) {
            progressRef.current.delete(node.id);
            setUploadList(prev =>
                prev.map(i => (i.id === node.id ? { ...i, progress: undefined } : i))
            );
        }
        // 슬롯을 기다리는 동안에도 일시정지 버튼이 보이므로 미리 만든다
        const pauseController = new AbortController();
        pauseControllerMapRef.current.set(node.id, pauseController);

        const createFunc = async () => {
            const fileToSend = new File([file], node.name, {
                type: file.type,
                // 청크 업로드 이어 올리기 지문에 쓴다 — 빼면 지금 시각이 되어 같은 파일을 다시 골라도 못 찾는다
                lastModified: file.lastModified,
            });
            const controller = new AbortController();
            controllerMapRef.current.set(node.id, controller);
            let sentMarked = false;
            const markSent = () => {
                if (sentMarked) return;
                sentMarked = true;
                sentLockRef.current.set(node.id, true);
                updateStatus(node.id, undefined, UPLOAD_STATUS.UPLOADING, undefined, url, query);
            };

            let res =
                fileToSend.size >= CHUNK_UPLOAD_THRESHOLD
                    ? await sendChunked(fileToSend, {
                          accountKey: user?.userSeq,
                          parentPfs,
                          currentSs,
                          existingResourceSeq,
                          saveType,
                          signal: controller.signal,
                          pauseSignal: pauseController.signal,
                          onProgress: (loaded, total) => updateProgress(node.id, loaded, total),
                          onSent: markSent,
                          onPhase: phase => updateItem(node.id, { phase }),
                      })
                    : USE_SINGLE_REQUEST;
            if (res === USE_SINGLE_REQUEST) {
                res = await postSingleUploadWithRetry(
                    () =>
                        api.PostForm<Schemas['ApiResponseFileUploadResponse']>(
                            'files',
                            {
                                file: fileToSend,
                                pfs: parentPfs,
                                ss: currentSs || undefined,
                                ...(existingResourceSeq
                                    ? { rs: existingResourceSeq, st: saveType }
                                    : {}),
                            },
                            null,
                            {
                                signal: controller.signal,
                                onUploadProgress: event => {
                                    if (!event) return;
                                    if (event.total && event.loaded >= event.total) markSent();
                                },
                            }
                        ),
                    controller.signal,
                    () => sentMarked
                );
            }

            if (res === UPLOAD_PAUSED) {
                markPaused(entry, url, query);
            } else if (res?.status === 201) {
                noteLateCancel(node.id);
                const uploadName = res?.data?.data?.resourceName;
                updateStatus(
                    node.id,
                    res?.data?.data?.resourceSeq,
                    UPLOAD_STATUS.DONE,
                    parentPfs,
                    url,
                    query,
                    uploadName
                );
                // 재시도 완료 -> 파일 목록 갱신
                setUpdateSuccess(true);
                const resourceSeq = res.data?.data?.resourceSeq;
                if (resourceSeq != null) {
                    const registered = await registerRecent(resourceSeq, currentSs || undefined);
                    if (!registered) showSnackbar(t('recent.register.fail'), 'error');
                }
            } else if (res?.errorCode === 'QUOTA_003') {
                updateStatus(node.id, undefined, UPLOAD_STATUS.FAILED, undefined, url, query);
                notifyQuotaExceeded();
            } else if (res?.errorCode === 'SYSTEM_CONFIG_007') {
                updateStatus(
                    node.id,
                    undefined,
                    UPLOAD_STATUS.CAPACITY_LIMIT_EXCEEDED,
                    undefined,
                    url,
                    query
                );
            } else if (!res) {
                // 재시도 중 다시 취소된 경우 → stoppedNodeMapRef에 재등록해 다음 재시도 가능하게 유지
                if (cancelMapRef.current.get(node.id)) {
                    stoppedNodeMapRef.current.set(node.id, entry);
                    markUserCancelled(node.id);
                    return;
                }
                updateStatus(node.id, undefined, UPLOAD_STATUS.FAILED, undefined, url, query);
                showSnackbar(t('upload.fail.general'), 'error');
            } else {
                updateStatus(node.id, undefined, UPLOAD_STATUS.FAILED, undefined, url, query);
                if (!notifyChunkFailure(res)) showSnackbar(t('upload.fail.general'), 'error');
            }
        };

        await runLimited(async () => {
            // limiter 슬롯 진입 시 재취소 여부 재확인
            if (cancelMapRef.current.get(node.id)) {
                stoppedNodeMapRef.current.set(node.id, entry);
                return;
            }
            if (pauseController.signal.aborted) {
                markPaused(entry, url, query);
                return;
            }
            await createFunc();
        });
    };

    /**
     * 일시정지 — 지금 보내던 파트만 끊고 서버 세션·올린 파트·이어 올리기 정보는 남긴다.
     * 상태는 sendChunked 가 UPLOAD_PAUSED 를 돌려줄 때 바꾼다(그 전에 바꾸면 재개를 눌렀을 때 아직 안 멈춘 업로드와 겹친다).
     * 서버 세션은 마지막 활동 후 1시간(upload.chunk.session-ttl) 안 이어 올리면 만료되어 처음부터 다시 올린다.
     */
    const pauseUpload = (item: UploadRow) => {
        pauseControllerMapRef.current.get(item.id)?.abort();
    };

    const markPaused = (entry: StoppedEntry, url: Origin['url'], query: Origin['query']) => {
        stoppedNodeMapRef.current.set(entry.node.id, entry);
        updateStatus(entry.node.id, undefined, UPLOAD_STATUS.PAUSED, undefined, url, query);
    };

    /** 일시정지한 업로드 취소 — 서버 세션까지 지운다. 항목은 남겨 '다시 올리기'로 처음부터 올릴 수 있게 한다 */
    const cancelPausedUpload = (item: UploadRow) => {
        const entry = stoppedNodeMapRef.current.get(item.id);
        const pausedFile = entry?.node.file;
        if (entry && pausedFile) {
            const file = new File([pausedFile], entry.node.name, {
                type: pausedFile.type,
                lastModified: pausedFile.lastModified,
            });
            discardPausedUpload(
                file,
                toChunkTarget({
                    accountKey: user?.userSeq,
                    parentPfs: entry.parentPfs,
                    currentSs: entry.currentSs,
                    existingResourceSeq: entry.existingResourceSeq,
                    saveType: entry.saveType,
                })
            );
        }
        progressRef.current.delete(item.id);
        setUploadList(prev =>
            prev.map(i =>
                i.id === item.id
                    ? { ...i, status: UPLOAD_STATUS.USER_CANCELLED, progress: undefined }
                    : i
            )
        );
    };

    const cancelFolderUpload = (folderId: string) => {
        setUploadList(prev => {
            const childFiles = prev.filter(
                item => item.rootId === folderId && item.type === 'file'
            );

            childFiles.forEach(file => {
                // 이미 서버에 전송 완료된 파일은 건드리지 않음
                if (sentLockRef.current.get(file.id)) return;

                // 취소 플래그 설정 (limiter 대기 중 실행 방지)
                cancelMapRef.current.set(file.id, true);

                // 전송 중인 요청 abort (아직 전송 완료 전인 파일)
                controllerMapRef.current.get(file.id)?.abort();
            });

            // UI 업데이트: 취소 대상 파일들을 '업로드취소' 상태로 변경
            return prev.map(item => {
                if (
                    item.rootId === folderId &&
                    item.type === 'file' &&
                    !sentLockRef.current.get(item.id) &&
                    (item.status === UPLOAD_STATUS.WAITING ||
                        item.status === UPLOAD_STATUS.UPLOADING)
                ) {
                    return { ...item, status: UPLOAD_STATUS.USER_CANCELLED };
                }
                return item;
            });
        });
    };

    const retryFolderUpload = (folderId: string) => {
        const cancelledFiles = uploadList.filter(
            item =>
                item.rootId === folderId &&
                item.type === 'file' &&
                item.status === UPLOAD_STATUS.USER_CANCELLED
        );
        if (cancelledFiles.length === 0) return;

        // 취소 플래그 해제
        cancelledFiles.forEach(file => {
            cancelMapRef.current.delete(file.id);
        });

        // stoppedNodeMapRef에 있는 파일 → 이미 limiter 큐를 떠난 파일 → retryUpload로 재등록
        // stoppedNodeMapRef에 없는 파일 → 아직 limiter 큐에 남아있는 파일 → cancelMapRef 삭제만으로 재개
        const filesToRetry = cancelledFiles.filter(file => stoppedNodeMapRef.current.has(file.id));
        const filesStillQueued = cancelledFiles.filter(
            file => !stoppedNodeMapRef.current.has(file.id)
        );

        // 큐에 남아있는 파일들 UI 상태 복원 ('업로드취소' → '대기')
        if (filesStillQueued.length > 0) {
            setUploadList(prev =>
                prev.map(item =>
                    filesStillQueued.some(f => f.id === item.id)
                        ? { ...item, status: UPLOAD_STATUS.WAITING }
                        : item
                )
            );
        }

        // stoppedNodeMapRef에 있는 파일들 재업로드
        filesToRetry.forEach(file => {
            retryUpload(file);
        });
    };

    /**
     * 업로드 함수를 실행하고 완료 콜백을 보장하는 래퍼
     *
     * - STOP 예외만 상위로 전파 (QUOTA 초과 등 전체 중단이 필요한 경우)
     * - 일반 실패는 내부에서 처리하고 전파하지 않음
     * - finally에서 onUploadComplete를 호출해 카운터를 증가시킴
     *   단, 폴더 업로드 시에는 onUploadComplete를 전달하지 않음
     *   (폴더 자체는 totalFilesToUpload 카운터 포함 대상x)
     */
    const withUploadWrapper = async (
        uploadFunc: () => Promise<void>,
        onUploadComplete?: () => void
    ) => {
        try {
            await uploadFunc();
        } catch (e) {
            if (e === STOP) throw STOP;
            // 일반 실패는 전파하지 않음
        } finally {
            onUploadComplete?.();
        }
    };

    /**
     * 업로드를 시작한 화면(공유자 ss·목록 위치). 멈춘 업로드의 entry 에 같이 남겨, 재개·다시 올리기·취소를
     * 다른 화면에서 눌러도 같은 대상으로 보낸다 — ss 는 이어 올리기 지문에도 들어가 바뀌면 세션을 못 찾는다
     */
    const currentOrigin = (): Origin => {
        const currentSs = single(router.query.ss);
        const query: Origin['query'] = {};
        const pfs = single(router.query.pfs);
        if (pfs) query.pfs = pfs;
        if (currentSs) query.ss = currentSs;
        return { currentSs, url: router.pathname.includes('shared') ? 'shared' : 'drive', query };
    };

    const uploadNodeRecursive = async (
        nodes: UploadTreeNode[],
        parentPfs: Seq,
        parentPath: string,
        onUploadComplete: () => void
    ): Promise<boolean> => {
        const origin = currentOrigin();
        const { currentSs, url, query } = origin;

        const fileJobs: Promise<void>[] = []; // 파일 작업만 따로 모아둠 (동시 업로드 요청을 위해)

        for (const node of nodes) {
            const currentPath = parentPath ? `${parentPath}/${node.name}` : node.name;

            if (node.type === 'folder') {
                updateStatus(node.id, undefined, UPLOAD_STATUS.UPLOADING, undefined, url, query);

                const createFunc = async () => {
                    const res = body(
                        await api.Post<Schemas['ApiResponseFolderUploadResponse']>('folders', {
                            fn: node.name,
                            pfs: parentPfs,
                            ss: currentSs || undefined,
                        })
                    );
                    if (!isApiError(res) && res?.code === 201) {
                        const newPfs = res.data?.resourceSeq;
                        const uploadName = res.data?.resourceName;
                        updateStatus(
                            node.id,
                            newPfs,
                            UPLOAD_STATUS.DONE,
                            undefined,
                            url,
                            query,
                            uploadName
                        );

                        if (node.children && node.children.length > 0) {
                            const ok = await uploadNodeRecursive(
                                node.children,
                                newPfs,
                                currentPath,
                                onUploadComplete
                            );
                            // 자식 업로드 실패 또는 QUOTA 초과 시 전체 중단
                            if (!ok) throw STOP;
                        }
                        setUpdateSuccess(true);
                    } else if (errorCodeOf(res) === 'QUOTA_003') {
                        // 저장 용량 초과: 남은 모든 업로드를 중단
                        // 플래그를 세팅해 checkExists 단계에 있는 파일도 즉시 실패 처리되도록 함
                        quotaExceededRef.current = true;
                        updateStatus(
                            node.id,
                            undefined,
                            UPLOAD_STATUS.FAILED,
                            undefined,
                            url,
                            query
                        );
                        notifyQuotaExceeded();
                        throw STOP;
                    } else {
                        // 일반 실패(권한 없음, 부모 폴더 삭제 등): 이 폴더만 실패 처리
                        // throw STOP을 던지지 않으므로 다른 형제 업로드는 계속 진행됨
                        // 하위 파일들은 업로드되지 않으므로 카운터 보정
                        updateStatus(
                            node.id,
                            undefined,
                            UPLOAD_STATUS.FAILED,
                            undefined,
                            url,
                            query
                        );
                        showSnackbar(t('upload.fail.general'), 'error');
                        const skipCount = countFilesInSubtree(node);
                        for (let i = 0; i < skipCount; i++) onUploadComplete?.();
                    }
                };

                try {
                    const exists = await checkExists(
                        {
                            resourceName: node.name,
                            resourceType: 'FOLDER',
                            ss: currentSs || undefined,
                        },
                        parentPfs || undefined
                    );

                    if (typeof exists === 'object' && exists.resourceSeq) {
                        const userConfirmed = await openDialog('alert', {
                            title: t('duplicateDialog.text1', {
                                resourceName: node.name,
                            }),
                            description: t('duplicateDialog.text2'),
                            buttonName: t('common.button.upload'),
                            cancelButtonName: t('common.button.cancel'),
                        });
                        if (userConfirmed) {
                            // 폴더는 onUploadComplete 전달x -> 폴더 자체는 totalFilesToUpload 카운터에 포함 대상x
                            // withUploadWrapper.finally에서 카운트를 올리면 completedUploads가 초과됨
                            // 하위 파일들의 onUploadComplete는 uploadNodeRecursive 재귀에서 처리됨
                            await withUploadWrapper(createFunc);
                        } else {
                            // 업로드 거부 시 하위 파일 수만큼 카운터 보정
                            // 이 폴더의 파일들은 totalFilesToUpload에 포함되어 있으나 업로드되지 않으므로
                            // 그 수만큼 onUploadComplete를 호출해 카운터가 완료 조건에 도달하게 함
                            const skipCount = countFilesInSubtree(node);
                            for (let i = 0; i < skipCount; i++) onUploadComplete?.();
                            removeItemFromList(node.id);
                            continue;
                        }
                    } else if (exists === true) {
                        // 중복 없음 → 새로 업로드 (폴더 onUploadComplete 전달하지 않음)
                        await withUploadWrapper(createFunc);
                    } else {
                        // checkExists API 요청 실패 → 실패 처리
                        // 하위 파일들은 업로드되지 않으므로 카운터 보정
                        updateStatus(
                            node.id,
                            undefined,
                            UPLOAD_STATUS.FAILED,
                            undefined,
                            url,
                            query
                        );
                        showSnackbar(t('upload.fail.general'), 'error');
                        const skipCount = countFilesInSubtree(node);
                        for (let i = 0; i < skipCount; i++) onUploadComplete?.();
                    }
                } catch (error) {
                    // STOP은 전체 중단이므로 카운터 보정 없이 상위로 전파
                    if (error === STOP) throw STOP;
                    // 예외로 폴더 업로드 중단 - 하위 파일 카운터 보정
                    updateStatus(node.id, undefined, UPLOAD_STATUS.FAILED, undefined, url, query);
                    const skipCount = countFilesInSubtree(node);
                    for (let i = 0; i < skipCount; i++) onUploadComplete?.();
                }
            } else if (node.type === 'file') {
                // 실제 업로드 시작 전 (프론트 → 서버 전송 중)일 때는 '대기'로 표시
                // 이미 취소된 파일은 USER_CANCELLED를 덮어쓰지 않음
                // (폴더 생성 완료 후 재귀 호출 시 취소 상태가 WAITING으로 되돌아가는 버그 방지)
                if (!cancelMapRef.current.get(node.id)) {
                    updateStatus(node.id, undefined, UPLOAD_STATUS.WAITING, undefined, url, query);
                }

                const createFunc = async (
                    existingResourceSeq: number | null = null,
                    saveType: SaveType | null = null
                ) => {
                    const fileToSend = new File([node.file], node.name, {
                        type: node.file.type,
                        // 청크 업로드 이어 올리기 지문에 쓴다 — 빼면 지금 시각이 되어 같은 파일을 다시 골라도 못 찾는다
                        lastModified: node.file.lastModified,
                    });

                    const controller = new AbortController();
                    controllerMapRef.current.set(node.id, controller);
                    const pauseController = new AbortController();
                    pauseControllerMapRef.current.set(node.id, pauseController);
                    sentLockRef.current.set(node.id, false);

                    let sentMarked = false;
                    // 요청 본문(청크면 모든 파트)을 다 보냈다 → 이 뒤로는 취소 불가
                    const markSent = () => {
                        if (sentMarked) return;
                        sentMarked = true;
                        sentLockRef.current.set(node.id, true);
                        updateStatus(
                            node.id,
                            undefined,
                            UPLOAD_STATUS.UPLOADING,
                            undefined,
                            url,
                            query
                        );
                    };

                    let res =
                        fileToSend.size >= CHUNK_UPLOAD_THRESHOLD
                            ? await sendChunked(fileToSend, {
                                  accountKey: user?.userSeq,
                                  parentPfs,
                                  currentSs,
                                  existingResourceSeq,
                                  saveType,
                                  signal: controller.signal,
                                  pauseSignal: pauseController.signal,
                                  onProgress: (loaded, total) =>
                                      updateProgress(node.id, loaded, total),
                                  onSent: markSent,
                                  onPhase: phase => updateItem(node.id, { phase }),
                              })
                            : USE_SINGLE_REQUEST;
                    if (res === USE_SINGLE_REQUEST) {
                        res = await postSingleUploadWithRetry(
                            () =>
                                api.PostForm<Schemas['ApiResponseFileUploadResponse']>(
                                    'files',
                                    {
                                        file: fileToSend,
                                        pfs: parentPfs,
                                        ss: currentSs || undefined,
                                        ...(existingResourceSeq
                                            ? { rs: existingResourceSeq, st: saveType }
                                            : {}),
                                    },
                                    null,
                                    {
                                        signal: controller.signal,
                                        onUploadProgress: event => {
                                            if (!event) return;
                                            if (event.total && event.loaded >= event.total) {
                                                markSent();
                                            }
                                        },
                                    }
                                ),
                            controller.signal,
                            () => sentMarked
                        );
                    }

                    if (res === UPLOAD_PAUSED) {
                        markPaused(
                            { node, parentPfs, existingResourceSeq, saveType, ...origin },
                            url,
                            query
                        );
                    } else if (res?.status === 201) {
                        noteLateCancel(node.id);
                        const uploadName = res?.data?.data?.resourceName;
                        updateStatus(
                            node.id,
                            res?.data?.data?.resourceSeq,
                            UPLOAD_STATUS.DONE,
                            parentPfs,
                            url,
                            query,
                            uploadName
                        );
                        setUpdateSuccess(true);
                        const resourceSeq = res.data?.data?.resourceSeq;
                        if (resourceSeq != null) {
                            const registered = await registerRecent(
                                resourceSeq,
                                currentSs || undefined
                            );
                            if (!registered) {
                                showSnackbar(t('recent.register.fail'), 'error');
                            }
                        }
                    } else if (res?.errorCode === 'QUOTA_003') {
                        // 저장 용량 초과: 플래그 세팅 후 전체 중단
                        quotaExceededRef.current = true;
                        updateStatus(
                            node.id,
                            undefined,
                            UPLOAD_STATUS.FAILED,
                            undefined,
                            url,
                            query
                        );
                        notifyQuotaExceeded();
                        throw STOP;
                    } else if (res?.errorCode === 'SYSTEM_CONFIG_007') {
                        // 관리자가 설정한 용량 제한 초과 → 이 파일만 실패 처리, 다른 업로드는 계속 진행
                        updateStatus(
                            node.id,
                            undefined,
                            UPLOAD_STATUS.CAPACITY_LIMIT_EXCEEDED,
                            undefined,
                            url,
                            query
                        );
                    } else if (!res) {
                        // 사용자가 직접 업로드 취소한 경우 → stoppedNodeMapRef에 저장해 재시도 가능하게 유지
                        if (cancelMapRef.current.get(node.id)) {
                            stoppedNodeMapRef.current.set(node.id, {
                                node,
                                parentPfs,
                                existingResourceSeq,
                                saveType,
                                ...origin,
                            });
                            markUserCancelled(node.id);
                            return;
                        }
                        // 일반 실패: 이 파일만 실패 처리, 다른 업로드는 계속 진행
                        updateStatus(
                            node.id,
                            undefined,
                            UPLOAD_STATUS.FAILED,
                            undefined,
                            url,
                            query
                        );
                        showSnackbar(t('upload.fail.general'), 'error');
                    } else {
                        // 일반 실패: 이 파일만 실패 처리, 다른 업로드는 계속 진행
                        updateStatus(
                            node.id,
                            undefined,
                            UPLOAD_STATUS.FAILED,
                            undefined,
                            url,
                            query
                        );
                        if (!notifyChunkFailure(res)) {
                            showSnackbar(t('upload.fail.general'), 'error');
                        }
                    }
                };

                // 파일 업로드 작업을 즉시 실행하지 않고 fileJobs에 등록
                // Promise.all로 일괄 관리하며, 실제 전송은 limiter가 제어
                const job = (async () => {
                    try {
                        // [Fix] 용량 초과가 이미 발생한 경우 checkExists 없이 즉시 실패 처리
                        // QUOTA_003 이후 checkExists 단계에 있는 파일이 불필요한 API 호출 및
                        // 중복 다이얼로그를 띄우는 것을 방지하고, unhandled rejection도 차단
                        if (quotaExceededRef.current) {
                            updateStatus(
                                node.id,
                                undefined,
                                UPLOAD_STATUS.FAILED,
                                undefined,
                                url,
                                query
                            );
                            onUploadComplete?.();
                            return;
                        }

                        // 폴더 업로드에 속한 파일은 중복 검사 제외, 개별로 올린 파일만 중복 검사 필요
                        if (!node.pfs) {
                            // [Fix] checkExists 호출 전에 취소 여부 먼저 확인
                            // 취소 버튼 클릭 후 checkExists가 완료되어 중복 다이얼로그가 뜨는 문제 방지
                            if (cancelMapRef.current.get(node.id)) {
                                stoppedNodeMapRef.current.set(node.id, {
                                    node,
                                    parentPfs,
                                    ...origin,
                                });
                                onUploadComplete?.();
                                return;
                            }

                            const exists = await checkExists(
                                {
                                    resourceName: node.name,
                                    resourceType: 'FILE',
                                    ss: currentSs || undefined,
                                },
                                parentPfs || undefined
                            );

                            // checkExists 완료 후 다시 취소 여부 확인
                            // checkExists 대기 중 취소된 경우 이름 중복 확인 다이얼로그가 뜨지 않도록 차단
                            if (cancelMapRef.current.get(node.id)) {
                                stoppedNodeMapRef.current.set(node.id, {
                                    node,
                                    parentPfs,
                                    ...origin,
                                });
                                onUploadComplete?.();
                                return;
                            }

                            if (typeof exists === 'object' && exists.resourceSeq) {
                                const existingResourceSeq = exists.resourceSeq;

                                const choice = await openDialog('fileDuplicate', {
                                    title: t('duplicateFileDialog.title'),
                                    description: t('duplicateFileDialog.description', {
                                        fileName: node.name,
                                    }),
                                    keepBothText: t('duplicateFileDialog.keepBoth'),
                                    replaceText: t('duplicateFileDialog.replace'),
                                });

                                if (choice === 'keepBoth') {
                                    await withUploadWrapper(createFunc, onUploadComplete);
                                    return;
                                } else if (choice === 'replace') {
                                    await withUploadWrapper(
                                        () => createFunc(existingResourceSeq, 'version'),
                                        onUploadComplete
                                    );
                                    return;
                                } else {
                                    onUploadComplete();
                                    removeItemFromList(node.id);
                                    return;
                                }
                            } else if (exists !== true) {
                                updateStatus(
                                    node.id,
                                    undefined,
                                    UPLOAD_STATUS.FAILED,
                                    undefined,
                                    url,
                                    query
                                );
                                showSnackbar(t('upload.fail.general'), 'error');
                                onUploadComplete();
                                return;
                            }
                        }

                        // limiter.run() 내부에서만 업로드를 실행 (동시 업로드 요청 최대 LIMIT개 유지)
                        await runLimited(async () => {
                            // limiter 슬롯 진입 직전에도 취소/용량초과 여부 재확인
                            // checkExists 완료 후 슬롯 대기 중 QUOTA_003이 발생한 경우도 차단
                            if (cancelMapRef.current.get(node.id)) {
                                stoppedNodeMapRef.current.set(node.id, {
                                    node,
                                    parentPfs,
                                    ...origin,
                                });
                                onUploadComplete?.();
                                return;
                            }
                            if (quotaExceededRef.current) {
                                updateStatus(
                                    node.id,
                                    undefined,
                                    UPLOAD_STATUS.FAILED,
                                    undefined,
                                    url,
                                    query
                                );
                                onUploadComplete?.();
                                return;
                            }

                            await withUploadWrapper(createFunc, onUploadComplete);
                        });
                    } catch (e) {
                        updateStatus(node.id, undefined, UPLOAD_STATUS.FAILED);
                        onUploadComplete(); // 에러 발생 파일도 카운터 완료 처리
                        if (e === STOP) throw STOP;
                    }
                })();
                fileJobs.push(job);
            }
        }

        // 모든 파일 작업 완료 대기 (폴더는 이미 순차적으로 await 완료됨)
        if (fileJobs.length > 0) {
            await Promise.all(fileJobs);
        }

        return true;
    };

    const totalUpload = useMemo(() => {
        const seen = new Set<string>();
        return uploadList.filter(item => {
            if (!item || !item.rootId) return false;
            if (seen.has(item.rootId)) {
                return false;
            } else {
                seen.add(item.rootId);
                return true;
            }
        });
    }, [uploadList]);

    const displayList = useMemo(() => {
        const resultList: DisplayRow[] = [];
        const allGroups = new Map<string, UploadRow[]>();

        uploadList.forEach(item => {
            const groupKey = item.rootId || item.id;
            const group = allGroups.get(groupKey) ?? [];
            group.push(item);
            allGroups.set(groupKey, group);
        });

        for (const group of allGroups.values()) {
            const folder = group.find(item => item.type === 'folder');

            if (folder) {
                const representativeItem: DisplayRow = { ...folder };
                representativeItem.isGroup = true;

                const filesInGroup = group.filter(item => item.type === 'file');
                representativeItem.totalFileCount = filesInGroup.length;
                representativeItem.successFileCount = filesInGroup.filter(
                    i => i.type === 'file' && i.status === UPLOAD_STATUS.DONE
                ).length;

                // 폴더 그룹 상태 우선순위: 대기 > 진행중 > 실패/취소 > 완료 > 업로드취소
                // 진행 중인 파일이 남아있으면 FAILED보다 WAITING/UPLOADING을 우선 표시
                // → 일부 실패 + 나머지 진행 중일 때 폴더가 FAILED로 보여 닫기 버튼이 차단되는
                //   UX 불일치 방지 (닫기 버튼은 uploadList 기준으로 UPLOADING/WAITING을 감지함)
                if (filesInGroup.some(item => item.status === UPLOAD_STATUS.WAITING))
                    representativeItem.status = UPLOAD_STATUS.WAITING;
                else if (filesInGroup.some(item => item.status === UPLOAD_STATUS.UPLOADING))
                    representativeItem.status = UPLOAD_STATUS.UPLOADING;
                else if (
                    group.some(
                        item =>
                            item.status === UPLOAD_STATUS.FAILED ||
                            item.status === UPLOAD_STATUS.CANCELLED
                    )
                )
                    representativeItem.status = UPLOAD_STATUS.FAILED;
                else if (group.every(item => item.status === UPLOAD_STATUS.DONE))
                    representativeItem.status = UPLOAD_STATUS.DONE;
                else if (group.some(item => item.status === UPLOAD_STATUS.USER_CANCELLED))
                    representativeItem.status = UPLOAD_STATUS.USER_CANCELLED;
                else representativeItem.status = UPLOAD_STATUS.WAITING;

                // 아직 취소 가능한 파일이 있는지 (sentLock=false인 대기/진행중 파일)
                representativeItem.canCancel = filesInGroup.some(
                    f =>
                        (f.status === UPLOAD_STATUS.WAITING ||
                            f.status === UPLOAD_STATUS.UPLOADING) &&
                        !sentLockRef.current.get(f.id)
                );

                resultList.push(representativeItem);
            } else {
                group.forEach(fileItem => {
                    resultList.push(fileItem);
                });
            }
        }

        return resultList;
    }, [uploadList]);

    const successUpload = useMemo(() => {
        return displayList.filter(item => item.status === UPLOAD_STATUS.DONE);
    }, [displayList]);

    const { handleUploadDialogPreview } = useDrivePreview({ t });

    if (!open) return null;
    return (
        <Paper
            elevation={3}
            sx={{
                position: 'absolute',
                bottom: 24,
                right: { md: 24, xs: '50%' },
                transform: { xs: 'translateX(50%)', md: 'none' },
                width: { sm: 380, xs: '90vw' },
                minHeight: 'min-content',
                borderRadius: 2.5,
                overflow: 'hidden',
                border: `1px solid #6b88ffcc`,
                boxShadow: 'none',
                zIndex: 1204,
            }}
        >
            <Box
                display="flex"
                alignItems="center"
                justifyContent="space-between"
                px={4}
                sx={{
                    cursor: 'pointer',
                    backgroundColor: palette.table_bg_selected,
                    borderBottom: `1px solid ${'#D1D8F5'}`,
                }}
                onClick={() => setCollOpen(!collOpen)}
            >
                <Box display="flex" alignItems="center" gap={2} sx={{ py: 2 }}>
                    {collOpen ? (
                        <BaseTooltip title={t('uploadProgressDialog.minimize')}>
                            <Image
                                src={'/common/chevron-chevron-stroke-16-down.svg'}
                                alt={'down'}
                                width={16}
                                height={16}
                            />
                        </BaseTooltip>
                    ) : (
                        <BaseTooltip title={t('uploadProgressDialog.maximize')}>
                            <Image
                                src={'/common/chevron-chevron-stroke-16-up.svg'}
                                alt={'up'}
                                width={16}
                                height={16}
                            />
                        </BaseTooltip>
                    )}
                    <Typography variant={'body5'} component={'div'} color={'text_tab_selected'}>
                        {t('uploadProgressDialog.uploadComplete', {
                            allCount: totalUpload.length,
                            doneCount: successUpload.length,
                        })}
                    </Typography>
                </Box>

                <BaseTooltip
                    title={
                        uploadList.find(
                            u =>
                                u?.status === UPLOAD_STATUS.UPLOADING ||
                                u?.status === UPLOAD_STATUS.WAITING
                        )
                            ? t('uploadProgressDialog.closeDisabledWhileUploading')
                            : t('common.button.close')
                    }
                >
                    <Image
                        onClick={e => {
                            e.stopPropagation();
                            // 대기(전송 중) 또는 진행중(서버 처리 중)인 파일이 있으면 닫기 차단
                            if (
                                uploadList.find(
                                    u =>
                                        u?.status === UPLOAD_STATUS.UPLOADING ||
                                        u?.status === UPLOAD_STATUS.WAITING
                                )
                            )
                                return;
                            handleClose();
                        }}
                        src={
                            uploadList.find(
                                u =>
                                    u?.status === UPLOAD_STATUS.UPLOADING ||
                                    u?.status === UPLOAD_STATUS.WAITING
                            )
                                ? '/common/icon-ic-table-close.4.svg'
                                : '/common/icon-ic-table-close.svg'
                        }
                        alt={'down'}
                        width={20}
                        height={20}
                    />
                </BaseTooltip>
            </Box>

            <Collapse in={collOpen}>
                <List
                    dense
                    sx={{
                        py: 3,
                        maxHeight: '300px',
                        overflowY: 'auto',
                    }}
                >
                    {displayList.map((item, index) => {
                        const itemName = item.name;
                        const currentStatus = item.status;
                        const isGroup = item.isGroup;
                        const type = item.type;
                        const itemKey = item.id || `${itemName}-${index}`;

                        return (
                            <StyledButton
                                variant={'text'}
                                size="small"
                                color="btn_white_bg_selected"
                                key={itemKey}
                                onMouseEnter={() => setHover(index + 1)}
                                onMouseLeave={() => setHover(null)}
                                onClick={async () => {
                                    if (
                                        currentStatus === UPLOAD_STATUS.UPLOADING ||
                                        currentStatus === UPLOAD_STATUS.FAILED
                                    )
                                        return;

                                    await handleUploadDialogPreview(item);
                                }}
                                sx={{
                                    width: '100%',
                                    height: 32,
                                    gap: 4,
                                    px: 4,
                                    display: 'flex',
                                    justifyContent: 'space-between',
                                }}
                            >
                                {/** 리소스 이름 영역 */}
                                <Stack
                                    direction={'row'}
                                    gap={2}
                                    alignItems="center"
                                    onClick={async e => {
                                        if (
                                            currentStatus === UPLOAD_STATUS.UPLOADING ||
                                            currentStatus === UPLOAD_STATUS.FAILED
                                        )
                                            return;
                                        e.preventDefault();
                                        e.stopPropagation();
                                        await handleUploadDialogPreview(item);
                                    }}
                                    sx={{
                                        flex: 1,
                                        minWidth: 0,
                                    }}
                                >
                                    <Image
                                        src={
                                            getFileByFileType(getFileExtension(itemName), type)?.src
                                        }
                                        alt={
                                            getFileByFileType(getFileExtension(itemName), type)
                                                ?.name
                                        }
                                        width={20}
                                        height={20}
                                    />
                                    <Typography noWrap variant={'body7'} color={'text_80'}>
                                        {itemName}
                                    </Typography>
                                </Stack>

                                {/** 리소스 업로드 상태 영역 */}
                                <Stack
                                    direction={'row'}
                                    alignItems={'center'}
                                    gap={3}
                                    sx={{
                                        flexShrink: 0,
                                        minWidth: 80,
                                        justifyContent: 'flex-end',
                                    }}
                                >
                                    {isGroup && (
                                        <ListItemText
                                            sx={{
                                                textAlign: 'right',
                                            }}
                                            primary={
                                                <Typography
                                                    noWrap
                                                    variant={'subtitle3'}
                                                    color={'text_60'}
                                                    component={'span'}
                                                >
                                                    {item.successFileCount}
                                                    <Typography
                                                        noWrap
                                                        variant={'body7'}
                                                        color={'text_80'}
                                                        component={'span'}
                                                    >
                                                        /{item.totalFileCount}
                                                    </Typography>
                                                </Typography>
                                            }
                                        />
                                    )}
                                    {!isGroup && <ChunkPhaseLabel item={item} t={t} />}
                                    <UploadStatusIcon
                                        item={item}
                                        isHovered={hover === index + 1}
                                        isSentLocked={sentLockRef.current.get(item.id)}
                                        onGoToLocation={() => {
                                            const qs = new URLSearchParams(item.query).toString();
                                            router.push(
                                                item.url === 'shared'
                                                    ? qs
                                                        ? `/shared?${qs}`
                                                        : '/shared'
                                                    : qs
                                                      ? `/drive?${qs}`
                                                      : '/drive'
                                            );
                                        }}
                                        onCancel={() => {
                                            // 1) 큐 대기 취소 플래그 설정
                                            cancelMapRef.current.set(item.id, true);
                                            // 2) 이미 요청이 시작된 경우(진행중)에는 abort
                                            controllerMapRef.current.get(item.id)?.abort();
                                            // 마무리(complete) 중 취소는 서버 결과를 기다린다 — 반영 전이면 '업로드취소', 이미 반영됐으면 완료
                                            if (item.phase === 'completing') {
                                                updateItem(item.id, { cancelling: true });
                                                return;
                                            }
                                            // UI 즉시 반영
                                            updateStatus(
                                                item.id,
                                                undefined,
                                                UPLOAD_STATUS.USER_CANCELLED,
                                                undefined,
                                                item.url,
                                                item.query
                                            );
                                        }}
                                        onCancelFolder={() => cancelFolderUpload(item.id)}
                                        onRetry={() => retryUpload(item)}
                                        onRetryFolder={() => retryFolderUpload(item.id)}
                                        onPause={() => pauseUpload(item)}
                                        onCancelPaused={() => cancelPausedUpload(item)}
                                        t={t}
                                    />
                                </Stack>
                            </StyledButton>
                        );
                    })}
                </List>
            </Collapse>
        </Paper>
    );
}
