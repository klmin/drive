import type { Body, Ok } from '@/types/api';
import { getItemExt, getOfficeFormat } from '@/shared/constants/FILES';
import type { ExtSource, OfficeFormat } from '@/shared/constants/FILES';
import api from '@/shared/utils/api';
import { body, isApiError } from '@/shared/utils/apiResponse';
import { resolveLocale } from '@/shared/utils/localeUtils';

type OpenRequest = Body<'/api/v1/office/client-sessions', 'post'>;
type OfficeApp = OpenRequest['app'];
type OpenType = 'edit' | 'view';
export type OfficeAuthMode = OpenRequest['authMode'];

/** 오피스로 여는 항목 — 소유자는 공유한 사람 → 항목 주인 → 나 순 */
export type OfficeItem = ExtSource & {
    resourceSeq: number;
    sharedByUserSeq?: number | null;
    userSeq?: number | null;
};
export type OfficeUser = { userSeq?: number; userLanguage?: string };

/** TFO 앱 계열 × 열기 방식 → 오피스 실행 모드 */
const OFFICE_MODES: Record<OfficeFormat, Record<OpenType, OfficeApp>> = {
    // 한워드
    word: { edit: 'WRITE_EDITOR', view: 'WRITE_VIEWER' },
    // 한셀
    sheet: { edit: 'CALC_EDITOR', view: 'CALC_VIEWER' },
    // 한쇼
    slide: { edit: 'SHOW_EDITOR', view: 'SHOW_VIEWER' },
    // PDF (편집 불가)
    pdf: { edit: 'PDF_VIEWER', view: 'PDF_VIEWER' },
};

const checkMode = (format: OfficeFormat | null, type: OpenType): OfficeApp | undefined =>
    format ? OFFICE_MODES[format][type] : undefined;

const requestOfficeUrl = async (
    item: OfficeItem | null | undefined,
    user: OfficeUser | null | undefined,
    type: OpenType,
    authMode: OfficeAuthMode
): Promise<string | undefined> => {
    if (!item || !user) return;
    const app = checkMode(getOfficeFormat(getItemExt(item)), type);
    if (!app) return;
    const configuration = await api.Get<Ok<'/api/v1/config/office', 'get'>>('config/office');
    if (
        isApiError(configuration) ||
        configuration?.data?.data?.officeConnectionType !== 'onPremise'
    )
        return;
    const response = await api.Post<Ok<'/api/v1/office/client-sessions', 'post'>>(
        'office/client-sessions',
        {
            ownerUserSeq: item.sharedByUserSeq || item.userSeq || user.userSeq,
            resourceSeq: item.resourceSeq,
            app,
            authMode,
            lang: resolveLocale(user.userLanguage).replace('-', '_'),
        } satisfies OpenRequest
    );
    const res = body(response);
    return isApiError(res) ? undefined : (res?.data?.url ?? undefined);
};

export const getOfficeViewUrl = (
    item: OfficeItem | null | undefined,
    user: OfficeUser | null | undefined,
    authMode?: OfficeAuthMode
) => requestOfficeUrl(item, user, 'view', authMode);
export const getOfficeEditUrl = (
    item: OfficeItem | null | undefined,
    user: OfficeUser | null | undefined,
    // eslint-disable-next-line @typescript-eslint/no-unused-vars -- 호출부 호환: 4번째 인자가 authMode
    isCreate = false,
    authMode?: OfficeAuthMode
) => requestOfficeUrl(item, user, 'edit', authMode);

// createDocument
export const createDocument = async (
    tt: Body<'/api/v1/documents', 'post'>['tt'],
    user: OfficeUser | null | undefined,
    pfs: number | '' = '',
    ss: number | '' = ''
) => {
    if (!tt || !user) {
        console.warn('No tt or user available for createOfficeDocumentAndGetEditUrl');
        return;
    }

    try {
        const res = await api.Post<Ok<'/api/v1/documents', 'post'>>(
            `documents`,
            {
                pfs,
                tt,
                ss,
            },
            null,
            {
                headers: {
                    'Accept-Language': resolveLocale(user.userLanguage),
                },
            }
        );
        return body(res);
    } catch (error) {
        console.error('createOfficeDocumentAndGetEditUrl', error);
    }
};
