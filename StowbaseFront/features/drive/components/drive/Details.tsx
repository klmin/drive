import { Box, Chip, Stack, Typography } from '@mui/material';
import { getItemExt } from '@/shared/constants/FILES';
import { useEffect, useState } from 'react';
import convertBytesToReadableSize from '@/shared/utils/math';
import dayjs from 'dayjs';
import { useTranslations } from 'use-intl';
import api from '@/shared/utils/api';
import { useRouter } from '@/shared/hooks/useRouter';
import Image from '@/shared/components/Image';
import ProfileImage from '@/shared/components/input/ProfileImage';
import useClientConfig from '@/shared/hooks/useClientConfig';
import useThumbnail from '@/features/drive/hooks/useThumbnail';
import palette from '@/shared/theme/palette';
import { useUser } from '@/shared/context/UserContext';
import { getResourceDetail } from '@/features/drive/apis/resourceApi';
import { piiCountsText, piiFindingNote } from '@/shared/utils/pii';
import { body, isApiError } from '@/shared/utils/apiResponse';
import type { Schemas } from '@/types/api';
import type { DriveRow } from '@/features/drive/components/drive/DriveRowCells';

type DetailsProps = {
    selectedDrive: DriveRow;
};

export default function Details({ selectedDrive }: DetailsProps) {
    const t = useTranslations();
    const router = useRouter();
    const { shareEnabled, documentAiEnabled } = useClientConfig();
    const user = useUser();
    const isExternalTenant = Number(selectedDrive?.ownerTenantSeq) !== Number(user?.tenantSeq);

    const isFile = selectedDrive?.resourceType === 'FILE';
    const shareSeq = selectedDrive?.shareSeq;
    const ss = selectedDrive?.sharedByUserSeq
        ? selectedDrive?.sharedByUserSeq
        : selectedDrive?.userSeq;
    const thumbnailUrl = useThumbnail(
        isFile ? selectedDrive?.resourceSeq : null,
        ss,
        selectedDrive?.resourceUpdateDate
    );
    const [sharedUsers, setShareUsers] = useState<Schemas['ShareUserListResponse'][]>([]);
    // 목록에 없는 값 — 민감정보 유형별 건수(등급이 있는 파일만)와 AI 분류(문서 AI 를 쓰는 테넌트의 휴지통 밖 파일만)
    const [pii, setPii] = useState<Schemas['Pii'] | null>(null);
    const [labels, setLabels] = useState<Schemas['Labels'] | null>(null);
    const needsDetail =
        isFile &&
        (!!selectedDrive?.piiLevel || (!!documentAiEnabled && !router.pathname.includes('/trash')));

    useEffect(() => {
        setPii(null);
        setLabels(null);
        if (!needsDetail) return;
        let active = true;
        getResourceDetail(selectedDrive.resourceSeq, { ss }).then(detail => {
            if (!active) return;
            setPii(detail?.pii ?? null);
            setLabels(detail?.labels ?? null);
        });
        return () => {
            active = false;
        };
        // eslint-disable-next-line react-hooks/exhaustive-deps
    }, [
        selectedDrive?.resourceSeq,
        selectedDrive?.piiLevel,
        selectedDrive?.resourceUpdateDate,
        needsDetail,
    ]);

    // 공유 받은 사용자 리스트
    const getShareUsers = async () => {
        const params = {
            ss: ss,
        };

        const res = body(
            await api.Get<Schemas['ApiResponseListShareUserListResponse']>(
                `shares/${shareSeq}/users`,
                { params }
            )
        );
        if (!isApiError(res) && res?.code === 200) {
            setShareUsers(res.data ?? []);
        }
    };

    useEffect(() => {
        if (!shareSeq) {
            setShareUsers([]);
            return;
        }

        getShareUsers();
    }, [selectedDrive]);

    return (
        <Box display={'flex'} flexDirection="column" gap={6}>
            {thumbnailUrl && (
                <Box
                    component={Image}
                    src={thumbnailUrl}
                    alt={t('dataDetail.thumbnail')}
                    sx={{
                        width: '100%',
                        maxHeight: 240,
                        objectFit: 'contain',
                        borderRadius: 1,
                        backgroundColor: palette.bg_subtle,
                    }}
                />
            )}
            <Stack direction="column" gap={1}>
                <Typography variant="subtitle3" color={'text_80'}>
                    {t('dataDetail.path')} :
                </Typography>
                <Typography variant="body7" color={'text_80'}>
                    {/** Detail 경로 시작이 공유 문서함인 경우 */}
                    {router.pathname.includes('/shared') ||
                    selectedDrive?.resourceLocation === 'SHARE'
                        ? t('common.label.shared')
                        : t('common.label.myDrive')}
                    /{selectedDrive?.fullPath}
                </Typography>
            </Stack>
            <Stack direction="row" gap={1}>
                <Typography variant="subtitle3" color={'text_80'}>
                    {t('dataDetail.format')} :
                </Typography>
                <Typography variant="body7" color={'text_80'}>
                    {getItemExt(selectedDrive) || (isFile ? t('dataDetail.etc') : 'folder')}
                </Typography>
            </Stack>
            {isFile && (
                <Stack direction="row" gap={1}>
                    <Typography variant="subtitle3" color={'text_80'}>
                        {t('common.label.fileSize')} :
                    </Typography>
                    <Typography variant="body7" color={'text_80'}>
                        {convertBytesToReadableSize(selectedDrive?.sizeByte || 0)}
                    </Typography>
                </Stack>
            )}
            {labels?.type && (
                <Stack direction="row" gap={1}>
                    <Typography variant="subtitle3" color={'text_80'}>
                        {t('documentLabel.typeTitle')} :
                    </Typography>
                    <Typography variant="body7" color={'text_80'}>
                        {t(`documentLabel.type.${labels.type}`)}
                    </Typography>
                </Stack>
            )}
            {!!labels?.tags?.length && (
                <Stack direction="column" gap={1}>
                    <Typography variant="subtitle3" color={'text_80'}>
                        {t('documentLabel.tagTitle')} :
                    </Typography>
                    <Stack direction="row" gap={0.75} flexWrap="wrap">
                        {labels.tags.map(tag => (
                            <Chip
                                key={tag}
                                size="small"
                                variant="outlined"
                                label={t(`documentLabel.tag.${tag}`)}
                            />
                        ))}
                    </Stack>
                </Stack>
            )}
            {pii && pii.level !== 'NONE' && (
                <Stack direction="column" gap={1}>
                    <Typography variant="subtitle3" color={'text_80'}>
                        {t(pii.level === 'HIGH' ? 'pii.detailHigh' : 'pii.detailLow')} :
                    </Typography>
                    <Typography variant="body7" color={'text_80'}>
                        {piiCountsText(pii.counts, t)}
                    </Typography>
                    {piiFindingNote(pii, t) && (
                        <Typography variant="body9" color={'text_60'}>
                            {piiFindingNote(pii, t)}
                        </Typography>
                    )}
                </Stack>
            )}
            <Stack direction="column" gap={1}>
                <Typography variant="subtitle3" color={'text_80'}>
                    {t('dataDetail.updateDate')} :
                </Typography>
                <Typography variant="body7" color={'text_80'}>
                    {dayjs(selectedDrive?.resourceUpdateDate).format('YYYY. M. D. H:mm')}
                </Typography>
            </Stack>
            <Stack direction="column" gap={1}>
                <Typography variant="subtitle3" color={'text_80'}>
                    {t('dataDetail.registerDate')} :
                </Typography>
                <Typography variant="body7" color={'text_80'}>
                    {dayjs(selectedDrive?.resourceRegisterDate).format('YYYY. M. D. H:mm')}
                </Typography>
            </Stack>
            <Stack direction="column" gap={1}>
                <Typography variant="subtitle3" color={'text_80'}>
                    {t('common.label.owner')} :
                </Typography>
                <Stack direction={'row'} alignItems={'center'} gap={2}>
                    <ProfileImage
                        src={api.getProfileImage(selectedDrive?.ownerSeq)}
                        alt={'share'}
                        width={20}
                        height={20}
                    />
                    <Typography variant="body7" color={'text_80'}>
                        {isExternalTenant
                            ? selectedDrive?.ownerName + `(${selectedDrive?.ownerTenantName})`
                            : selectedDrive?.ownerName}
                    </Typography>
                </Stack>
            </Stack>
            {/** 공유 기능이 활성화된 경우에만 공유받은 사용자 표시
             * 현재는 공유 기능을 비활성화하면 모든 공유가 해제되므로
             * 공유받은 사용자가 표시될 상황이 없음.
             */}
            {shareEnabled && sharedUsers.length > 0 && (
                <Stack direction="column" gap={1}>
                    <Typography variant="subtitle3" color={'text_80'}>
                        {t('dataDetail.share')} :
                    </Typography>
                    <Stack direction="row" alignItems="center" gap={2} flexWrap="wrap">
                        {sharedUsers.map((sharedUser, index) => (
                            <Stack key={index} direction={'row'} alignItems={'center'} gap={2}>
                                <ProfileImage
                                    src={api.getProfileImage(sharedUser?.userSeq)}
                                    alt={'share'}
                                    width={20}
                                    height={20}
                                />
                                <Typography variant="body7" color={'text_80'}>
                                    {/** isExternalTenant */}
                                    {sharedUser?.tenantSeq !== user?.tenantSeq
                                        ? sharedUser?.userName + `(${sharedUser?.tenantName})`
                                        : sharedUser?.userName}
                                    {index < sharedUsers.length - 1 ? ',' : ''}
                                </Typography>
                            </Stack>
                        ))}
                    </Stack>
                </Stack>
            )}
        </Box>
    );
}
