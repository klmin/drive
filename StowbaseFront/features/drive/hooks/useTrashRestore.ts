import { useCallback } from 'react';
import { useTranslations } from 'use-intl';
import api from '@/shared/utils/api';
import checkExists from '@/features/drive/utils/checkExists';
import { useDialog } from '@/shared/provider/DialogProvider';
import { useSnackbarContext } from '@/shared/provider/SnackbarProvider';
import type { Schemas } from '@/types/api';
import type { ResourceItem } from '@/types/resource';
import { isApiError } from '@/shared/utils/apiResponse';

type Seq = NonNullable<ResourceItem['resourceSeq']>;

/** 원래 부모 폴더가 살아 있는지(pe) 판정, 같은 부모는 한 번만 조회한다. */
const resolveParentExists = async (list: ResourceItem[]): Promise<Map<ResourceItem, boolean>> => {
    const cache = new Map<number, boolean>();
    const result = new Map<ResourceItem, boolean>();
    for (const item of list) {
        const parentSeq = item?.parentFolderSeq;
        if (!parentSeq) {
            result.set(item, false);
            continue;
        }
        if (!cache.has(parentSeq)) {
            const res = await api.Get<Schemas['ApiResponseResourceDetailResponse']>(
                `resources/${parentSeq}`,
                {}
            );
            cache.set(parentSeq, !isApiError(res) && res?.status === 200);
        }
        result.set(item, cache.get(parentSeq) === true);
    }
    return result;
};

/**
 * 휴지통 항목 복원 공통 처리. 확인 다이얼로그와 결과 스낵바는 선택 개수와 무관하게 한 번만 띄운다.
 *
 * @param onRestored 복원 성공 항목 반영
 */
export default function useTrashRestore({
    onRestored,
}: { onRestored?: (restoredSeqs: Seq[]) => unknown } = {}): {
    /** 복원 시도 여부 (확인 다이얼로그 취소 시 false) */
    restoreItems: (items: ResourceItem | ResourceItem[] | null | undefined) => Promise<boolean>;
} {
    const t = useTranslations();
    const { openDialog } = useDialog();
    const { showSnackbar } = useSnackbarContext();

    const restoreItems = useCallback(
        async (items: ResourceItem | ResourceItem[] | null | undefined) => {
            const list = (Array.isArray(items) ? items : [items]).filter(
                (item): item is ResourceItem => Boolean(item)
            );
            if (!list.length) return false;

            const peMap = await resolveParentExists(list);
            const toRoot = list.filter(item => item?.parentFolderSeq && !peMap.get(item));
            let rootDesc: string | undefined;
            if (toRoot.length) {
                rootDesc =
                    list.length === 1
                        ? t('restoreToRootDialog.text2')
                        : t('restoreToRootDialog.multiple');
            }

            const confirmed = await openDialog('alert', {
                title: t('common.dialog.restore.title'),
                description: rootDesc,
                buttonName: t('common.action.restore'),
            });
            if (!confirmed) return false;

            const restoredSeqs: Seq[] = [];
            let failCount = 0;

            for (const item of list) {
                const pe = peMap.get(item);
                const exists = await checkExists(item, pe ? item?.parentFolderSeq : undefined);
                if (!exists) {
                    failCount++;
                    continue;
                }
                if (typeof exists === 'object' && exists.resourceSeq) {
                    const proceed = await openDialog('alert', {
                        title: t('duplicateDialog.text1', {
                            resourceName: item.resourceName ?? '',
                        }),
                        description: t('duplicateDialog.text2'),
                        buttonName: t('common.button.upload'),
                    });
                    if (!proceed) continue;
                }

                const res = await api.Patch<Schemas['ApiResponseVoid']>(
                    item?.resourceType === 'FOLDER'
                        ? `trash/folders/${item.resourceSeq}/restore`
                        : `trash/files/${item.resourceSeq}/restore`,
                    { pe }
                );
                if (!isApiError(res) && res?.status === 200)
                    restoredSeqs.push(item.resourceSeq as Seq);
                else failCount++;
            }

            if (restoredSeqs.length && !failCount) {
                showSnackbar(t('restore.success'), 'success');
            } else if (restoredSeqs.length) {
                showSnackbar(
                    t('restore.partial', { success: restoredSeqs.length, fail: failCount }),
                    'warning'
                );
            } else if (failCount) {
                showSnackbar(t('restore.fail'), 'error');
            }

            if (restoredSeqs.length) await onRestored?.(restoredSeqs);
            return true;
        },
        [openDialog, showSnackbar, t, onRestored]
    );

    return { restoreItems };
}
