import { useSnackbarContext } from '@/provider/SnackbarProvider';
import type { Schemas } from '@/types/api';
import type { Translate } from '@/types/i18n';
import type { ResourceItem } from '@/types/resource';
import api, { getBaseURL } from '@/utils/api';
import { body, errorCodeOf, isApiError, isAxiosResponse } from '@/utils/apiResponse';
import { malwareErrorMessage } from '@/utils/malware';

type DownloadLink = Schemas['ApiResponseDownloadLinkResponse'];

export type DriveDownload = {
    /** 하나면 바로, 여럿이면 zip 으로 내려받고 onClose */
    handleDownload: (target: ResourceItem | ResourceItem[]) => Promise<void>;
    singleDownload: (item: ResourceItem) => Promise<void>;
};

export function useDriveDownload({
    onClose = () => {},
    t,
}: {
    onClose?: () => void;
    t: Translate;
}): DriveDownload {
    const { showSnackbar } = useSnackbarContext();

    const singleDownload = async (item: ResourceItem) => {
        try {
            const res = await api.Get<DownloadLink>(
                item?.resourceType === 'FILE'
                    ? `files/${item.resourceSeq}/download-token`
                    : `folders/${item.resourceSeq}/download-token`,
                {
                    params: {
                        ss: item.sharedByUserSeq || item.userSeq || undefined,
                    },
                }
            );

            // API는 "/api/v1/files/download?dt=xxxxx" 이런 상대경로를 반환
            // 실패 값이 null·undefined 면 여기서 던져 catch 로 간다
            if ((res as { status?: unknown }).status === 200 && isAxiosResponse(res)) {
                const signedUrl = getBaseURL() + res.data.data!.linkUrl; // 200 이면 data 가 있다 — 없으면 던져 catch 로(원래 동작)
                // eslint-disable-next-line no-restricted-syntax -- API 가 준 절대 다운로드 URL(기준 주소에 접두 포함)이라 화면 경로가 아니다
                window.location.href = signedUrl;
            } else if (errorCodeOf(res) === 'REQUEST_013') {
                // 요청 수 제한(429) — 폴더 zip 다운로드 링크 발급
                showSnackbar(t('download.tooManyRequests'), 'error');
            } else {
                showSnackbar(
                    malwareErrorMessage(errorCodeOf(res), t) ?? t('download.single.fail'),
                    'error'
                );
            }
        } catch (err) {
            console.log(err);
            showSnackbar(t('download.single.fail'), 'error');
        }
    };

    const multiDownload = async (items: ResourceItem[]) => {
        try {
            const res = body(
                await api.Post<DownloadLink>('resources/download-token', {
                    rl: items.map(i => ({
                        ss: i?.sharedByUserSeq || i?.userSeq || undefined,
                        rs: i?.resourceSeq,
                    })),
                })
            );

            // 실패 값이 null·undefined 면 여기서 던져 catch 로 간다
            if ((res as { code?: unknown }).code === 200 && !isApiError(res)) {
                // POST 요청은 code로 상태 확인, Status 없음
                const signedUrl = getBaseURL() + res!.data!.linkUrl; // 위 code 판정을 지났으면 있다 — 없으면 던져 catch 로(원래 동작)
                console.log('signedUrl', signedUrl);
                // eslint-disable-next-line no-restricted-syntax -- API 가 준 절대 다운로드 URL(기준 주소에 접두 포함)이라 화면 경로가 아니다
                window.location.href = signedUrl;
            } else if (errorCodeOf(res) === 'REQUEST_013') {
                // 요청 수 제한(429) — zip 다운로드 링크 발급
                showSnackbar(t('download.tooManyRequests'), 'error');
            } else {
                showSnackbar(
                    malwareErrorMessage(errorCodeOf(res), t) ?? t('download.multiple.fail'),
                    'error'
                );
            }
        } catch (err) {
            console.log(err);
            showSnackbar(t('download.multiple.fail'), 'error');
        }
    };

    const handleDownload = async (target: ResourceItem | ResourceItem[]) => {
        const items = Array.isArray(target) ? target : [target];

        if (items.length === 1) {
            await singleDownload(items[0]);
        } else {
            await multiDownload(items);
        }

        onClose();
    };

    return { handleDownload, singleDownload };
}
