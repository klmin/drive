import Image from '@/shared/components/Image';
import dayjs from 'dayjs';
import { ButtonBase, Link, Stack, Typography } from '@mui/material';
import { useTranslations } from 'use-intl';
import palette from '@/shared/theme/palette';
import { useRouter } from '@/shared/hooks/useRouter';
import { getFileByFileType } from '@/shared/constants/FILES';
import convertBytesToReadableSize from '@/shared/utils/math';
import { toSearchPageQuery } from '@/features/assistant/utils/assistantCriteria';
import ContentHighlight from '@/shared/components/ContentHighlight';
import type { AssistantCriteria } from '@/features/assistant/utils/assistantCriteria';
import type { Schemas } from '@/types/api';

export type AssistantFile = Schemas['File'];

type AssistantFilesProps = {
    files: AssistantFile[] | null | undefined;
    criteria: AssistantCriteria;
    scoped: boolean;
    onOpen: (file: AssistantFile) => void;
};

type FileRowProps = {
    file: AssistantFile;
    onOpen: (file: AssistantFile) => void;
};

/**
 * 찾기 결과(FILES 턴) — 아이콘·이름·소유자·수정일·크기, 본문이 맞았으면 하이라이트 한 줄.
 * 누르면 파일 미리보기 / 폴더 열기(onOpen). 지금 볼 수 없는 파일(available=false)은 이름 없이 회색으로.
 * 아래 "검색 화면에서 모두 보기" — 같은 조건의 전체 검색(나머지 결과·우클릭 메뉴는 거기서).
 */
export default function AssistantFiles({ files, criteria, scoped, onOpen }: AssistantFilesProps) {
    const t = useTranslations();
    const router = useRouter();
    if (!files?.length) {
        return (
            <Typography variant="body7" color="text_60" component="p">
                {t('assistant.noFiles')}
            </Typography>
        );
    }
    const { query, notApplied } = toSearchPageQuery(criteria, { scoped });
    return (
        <Stack gap={1}>
            <Typography variant="body9" color="text_60">
                {t('assistant.filesFound', { count: files.length })}
            </Typography>
            <Stack component="ul" gap={0.5} sx={{ m: 0, p: 0, listStyle: 'none' }}>
                {files.map(file => (
                    <li key={`${file.ss}:${file.resourceSeq}`}>
                        {file.available ? (
                            <FileRow file={file} onOpen={onOpen} />
                        ) : (
                            <Typography variant="body8" color="text_40" sx={{ px: 1, py: 0.75 }}>
                                {t('assistant.sourceUnavailable')}
                            </Typography>
                        )}
                    </li>
                ))}
            </Stack>
            <Stack direction="row" alignItems="center" gap={1} flexWrap="wrap">
                {/* 테넌트 접두(/t/{slug})는 useRouter 가 붙인다 */}
                <Link
                    component="button"
                    type="button"
                    underline="hover"
                    onClick={() => router.push({ pathname: '/search', query })}
                >
                    <Typography variant="body8" component="span">
                        {t('assistant.viewAllInSearch')}
                    </Typography>
                </Link>
                {notApplied.length > 0 && (
                    <Typography variant="body9" color="text_40">
                        {notApplied.map(key => t(`assistant.notAppliedInSearch.${key}`)).join(' ')}
                    </Typography>
                )}
            </Stack>
        </Stack>
    );
}

function FileRow({ file, onOpen }: FileRowProps) {
    const icon = getFileByFileType(file.ext, file.resourceType);
    const meta = [
        file.ownerName,
        file.updateDate && dayjs(file.updateDate).format('YYYY-MM-DD HH:mm'),
        file.resourceType === 'FILE' &&
            file.sizeByte != null &&
            convertBytesToReadableSize(file.sizeByte),
    ].filter(Boolean);
    return (
        <ButtonBase
            onClick={() => onOpen(file)}
            sx={{
                width: '100%',
                justifyContent: 'flex-start',
                textAlign: 'left',
                gap: 1.5,
                px: 1,
                py: 0.75,
                borderRadius: 1,
                '&:hover': { bgcolor: palette.menu_item_selected_bg },
            }}
        >
            <Image src={icon.src} alt={icon.name} width={24} height={24} />
            <Stack sx={{ minWidth: 0, flex: 1 }}>
                <Typography variant="body8" color="text_80" noWrap title={file.name ?? undefined}>
                    {file.name}
                </Typography>
                <Typography variant="body9" color="text_60" noWrap>
                    {meta.join(' · ')}
                </Typography>
                {file.contentHighlight && <ContentHighlight text={file.contentHighlight} />}
            </Stack>
        </ButtonBase>
    );
}
