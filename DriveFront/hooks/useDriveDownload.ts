import { useSnackbarContext } from '@/provider/SnackbarProvider';
import api, { getBaseURL } from '@/utils/api';
import { malwareErrorMessage } from '@/utils/malware';

export function useDriveDownload({ onClose = () => {}, t }) {
    const { showSnackbar } = useSnackbarContext();

    const singleDownload = async item => {
        try {
            const res = await api.Get(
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
            if (res.status === 200) {
                const signedUrl = getBaseURL() + res.data.data.linkUrl;
                // eslint-disable-next-line no-restricted-syntax -- API 가 준 절대 다운로드 URL(기준 주소에 접두 포함)이라 화면 경로가 아니다
                window.location.href = signedUrl;
            } else if (res?.errorCode === 'REQUEST_013') {
                // 요청 수 제한(429) — 폴더 zip 다운로드 링크 발급
                showSnackbar(t('download.tooManyRequests'), 'error');
            } else {
                showSnackbar(
                    malwareErrorMessage(res?.errorCode, t) ?? t('download.single.fail'),
                    'error'
                );
            }
        } catch (err) {
            console.log(err);
            showSnackbar(t('download.single.fail'), 'error');
        }
    };

    const multiDownload = async items => {
        try {
            const res = await api.Post('resources/download-token', {
                rl: items.map(i => ({
                    ss: i?.sharedByUserSeq || i?.userSeq || undefined,
                    rs: i?.resourceSeq,
                })),
            });

            if (res.code === 200) {
                // POST 요청은 code로 상태 확인, Status 없음
                const signedUrl = getBaseURL() + res.data.linkUrl;
                console.log('signedUrl', signedUrl);
                // eslint-disable-next-line no-restricted-syntax -- API 가 준 절대 다운로드 URL(기준 주소에 접두 포함)이라 화면 경로가 아니다
                window.location.href = signedUrl;
            } else if (res?.errorCode === 'REQUEST_013') {
                // 요청 수 제한(429) — zip 다운로드 링크 발급
                showSnackbar(t('download.tooManyRequests'), 'error');
            } else {
                showSnackbar(
                    malwareErrorMessage(res?.errorCode, t) ?? t('download.multiple.fail'),
                    'error'
                );
            }
        } catch (err) {
            console.log(err);
            showSnackbar(t('download.multiple.fail'), 'error');
        }
    };

    const handleDownload = async target => {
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
