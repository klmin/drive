import type { Dispatch, SetStateAction } from 'react';
import { useDialog } from '@/shared/provider/DialogProvider';
import { useSnackbarContext } from '@/shared/provider/SnackbarProvider';
import type { Schemas } from '@/types/api';
import type { Translate } from '@/types/i18n';
import api from '@/shared/utils/api';
import { isApiError } from '@/shared/utils/apiResponse';

/** 계정 목록 행 */
export type UserRow = { userSeq?: number | null; userName?: string | null };

type Handler = (items: UserRow[]) => Promise<void>;

/** 관리자·사용자 탈퇴와 탈퇴 대기 계정 영구 삭제 — 확인 다이얼로그 → 처리 → 목록 반영 */
export function useUserDelete({
    onClose = () => {},
    t,
    setCheckItems,
    getData,
    refreshLicense = () => {},
    listPatch,
}: {
    onClose?: () => void;
    t: Translate;
    setCheckItems: Dispatch<SetStateAction<UserRow[]>>;
    getData: (isNewSearch?: boolean) => unknown;
    refreshLicense?: () => unknown;
    /** 있으면 목록을 다시 읽지 않고 삭제된 행만 뺀다(userSeq 로 찾는다) */
    listPatch?: { remove: (seqs: (number | null | undefined)[]) => void };
}): {
    handleDeleteAdmin: Handler;
    handleDeleteUser: Handler;
    handleCompletelyDeleteUser: Handler;
} {
    const { openDialog } = useDialog();
    const { showSnackbar } = useSnackbarContext();

    const handleDeleteAdmin: Handler = async items => {
        let successCount = 0;
        let failCount = 0;

        const userName = items[0].userName;
        openDialog('alert', {
            title: t('deleteAdminDialog.title'),
            description:
                items.length > 1
                    ? t('deleteAdminDialog.textMultiple', { count: items.length })
                    : t('deleteAdminDialog.textSingle', { userName: userName ?? '' }),
            onClick: async () => {
                const deletedSeqs: (number | null | undefined)[] = [];
                for (const item of items) {
                    const res = await api.Patch<Schemas['ApiResponseVoid']>(
                        `admins/users/${item?.userSeq}/withdraw`,
                        {}
                    );

                    if (!isApiError(res) && res?.status === 200) {
                        successCount++;
                        deletedSeqs.push(item?.userSeq);
                    } else {
                        failCount++;
                    }
                }

                if (successCount > 0 && failCount === 0) {
                    showSnackbar(t('adminAdmins.delete.success'), 'success');
                } else if (successCount > 0 && failCount > 0) {
                    showSnackbar(
                        t('adminAdmins.delete.partial', { success: successCount, fail: failCount }),
                        'warning'
                    );
                } else {
                    showSnackbar(t('adminAdmins.delete.fail'), 'error');
                }

                setCheckItems([]);
                // 목록을 다시 읽지 않고 삭제된 행만 제거해 스크롤 위치를 유지한다
                if (listPatch) {
                    listPatch.remove(deletedSeqs);
                } else {
                    await getData(true);
                }
                refreshLicense();
            },
        });

        onClose();
    };

    const handleDeleteUser: Handler = async items => {
        let successCount = 0;
        let failCount = 0;

        openDialog('alert', {
            title: t('deleteUserDialog.title'),
            description:
                items.length > 1
                    ? t('deleteUserDialog.textMultiple', { n: items.length })
                    : t('deleteUserDialog.textSingle'),
            onClick: async () => {
                const deletedSeqs: (number | null | undefined)[] = [];
                for (const item of items) {
                    const res = await api.Patch<Schemas['ApiResponseVoid']>(
                        `admins/users/${item?.userSeq}/withdraw`,
                        {}
                    );

                    if (!isApiError(res) && res?.status === 200) {
                        successCount++;
                        deletedSeqs.push(item?.userSeq);
                    } else {
                        failCount++;
                    }
                }

                if (successCount > 0 && failCount === 0) {
                    showSnackbar(
                        items.length > 1
                            ? t('adminUsers.delete.successMultiple', { n: items.length })
                            : t('adminUsers.delete.successSingle'),
                        'success'
                    );
                } else if (successCount > 0 && failCount > 0) {
                    showSnackbar(
                        t('adminUsers.delete.partial', { success: successCount, fail: failCount }),
                        'warning'
                    );
                } else {
                    showSnackbar(t('adminUsers.delete.fail'), 'error');
                }

                setCheckItems([]);
                // 목록을 다시 읽지 않고 삭제된 행만 제거해 스크롤 위치를 유지한다
                if (listPatch) {
                    listPatch.remove(deletedSeqs);
                } else {
                    await getData(true);
                }
                refreshLicense();
            },
        });

        onClose();
    };

    const handleCompletelyDeleteUser: Handler = async items => {
        openDialog('alert', {
            title: t('completelyDeleteAccountDialog.title'),
            description:
                items.length > 1
                    ? t('completelyDeleteAccountDialog.textMultiple', { n: items.length })
                    : t('completelyDeleteAccountDialog.textSingle'),
            buttonName: t('common.action.hardDelete'),
            onClick: async () => {
                const res = await api.Patch<Schemas['ApiResponseVoid']>(
                    `admins/users/pending-delete/permanent-delete`,
                    { ul: items.map(item => item.userSeq) }
                );
                // 실패 값이 null·undefined 면 여기서 던진다(원래 동작)
                const ok = (res as { status?: unknown }).status === 200;

                if (ok) {
                    showSnackbar(
                        items.length > 1
                            ? t('pendingDeletion.delete.successMultiple', { n: items.length })
                            : t('pendingDeletion.delete.successSingle'),
                        'success'
                    );
                } else {
                    showSnackbar(t('pendingDeletion.delete.fail'), 'error');
                }

                setCheckItems([]);
                if (listPatch && ok) {
                    listPatch.remove(items.map(item => item.userSeq));
                } else {
                    await getData(true);
                }
                refreshLicense();
            },
        });

        onClose();
    };

    return { handleDeleteAdmin, handleDeleteUser, handleCompletelyDeleteUser };
}
