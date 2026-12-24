import AlertDialog from '@/shared/components/dialog/AlertDialog';
import AddUserGroupDialog from '@/features/drive/components/dialog/AddUserGroupDialog';
import FileCopyDialog from '@/features/drive/components/dialog/FileCopyDialog';
import FileMoveDialog from '@/features/drive/components/dialog/FileMoveDialog';
import FolderNameDialog from '@/features/drive/components/dialog/FolderNameDialog';
import FindPassword from '@/features/identity/components/dialog/FindPassword';
import FileNameDialog from '@/features/drive/components/dialog/FileNameDialog';
import FolderFixDialog from '@/features/drive/components/dialog/FolderFixDialog';
import FolderCreateDialog from '@/features/drive/components/dialog/FolderCreateDialog';
import UploadDialog from '@/features/drive/components/dialog/UploadDialog';
import PendingUploadsDialog from '@/features/drive/components/dialog/PendingUploadsDialog';
import ChangePassword from '@/features/identity/components/dialog/ChangePassword';
import InitialPasswordChangeDialog from '@/features/identity/components/dialog/InitialPasswordChangeDialog';
import PreviewDialog from '@/features/drive/components/dialog/PreviewDialog';
import VersionDialog from '@/features/drive/components/dialog/Version';
import VersionCompareDialog from '@/features/drive/components/dialog/VersionCompareDialog';
import { useRouter } from '@/shared/hooks/useRouter';
import UpdateUserDialog from '@/features/admin/components/dialog/UpdateUserDialog';
import RegisterUserDialog from '@/features/admin/components/dialog/RegisterUserDialog';
import BulkUserImportDialog from '@/features/admin/components/dialog/BulkUserImportDialog';
import FileDuplicateDialog from '@/features/drive/components/dialog/FileDuplicateDialog';
import AddAdminApiKeyDialog from '@/features/admin/components/dialog/AddAdminApiKeyDialog';
import AddUserApiKeyDialog from '@/features/identity/components/dialog/AddUserApiKeyDialog';
import AddSuperAdminApiKeyDialog from '@/features/super-admin/components/dialog/AddSuperAdminApiKeyDialog';
import AddTenantApiKeyDialog from '@/features/super-admin/components/dialog/AddTenantApiKeyDialog';
import TenantLicenseDialog from '@/features/super-admin/components/dialog/TenantLicenseDialog';
import TenantOfficeDialog from '@/features/super-admin/components/dialog/TenantOfficeDialog';
import ReissueApiKeyCompleteDialog from '@/shared/components/dialog/ReissueApiKeyCompleteDialog';
import UpdateApiKeyExpireDateDialog from '@/shared/components/dialog/UpdateApiKeyExpireDateDialog';
import FileShareDialog from '@/features/drive/components/dialog/FileShareDialog';
import AddTenantDialog from '@/features/super-admin/components/dialog/AddTenantDialog';
import UpdateTenantDialog from '@/features/super-admin/components/dialog/UpdateTenantDialog';
import { ROUTES } from '@/shared/constants/routes';
import type { ComponentType } from 'react';
import type { DialogsProps } from '@/shared/provider/DialogProvider';

/**
 * 종류 이름 → 다이얼로그. 열 때 넘기는 props 는 종류마다 다르고(DialogProvider 의 DialogProps 는 느슨한 맵),
 * JS 로 남은 다이얼로그는 구조 분해한 props 를 모두 필수로 추론해 공통 props 타입으로 묶이지 않는다.
 */
// TODO(ts): 다이얼로그를 다 옮긴 뒤 종류 이름 ↔ props 를 openDialog 와 묶어 좁힌다
// eslint-disable-next-line @typescript-eslint/no-explicit-any
type DialogComponent = ComponentType<any>;

export default function GlobalDialog({ dialogs }: DialogsProps) {
    const router = useRouter();

    if (!dialogs || dialogs.length === 0) {
        return null;
    }

    if (router.pathname === ROUTES.LOGIN) {
        dialogs = dialogs.filter(d => d.type !== 'uploadFiles');
    }

    const modalMap: Record<string, DialogComponent> = {
        alert: AlertDialog,
        addUser: AddUserGroupDialog,
        fileName: FileNameDialog,
        fileCopy: FileCopyDialog,
        fileMove: FileMoveDialog,
        fileShare: FileShareDialog,
        folderFix: FolderFixDialog,
        folderCreate: FolderCreateDialog,
        folderName: FolderNameDialog,
        findPassword: FindPassword,
        changePassword: ChangePassword,
        initialPasswordChange: InitialPasswordChangeDialog,
        uploadFiles: UploadDialog,
        pendingUploads: PendingUploadsDialog,
        preview: PreviewDialog,
        version: VersionDialog,
        versionCompare: VersionCompareDialog,
        updateUser: UpdateUserDialog,
        registerUser: RegisterUserDialog,
        bulkUserImport: BulkUserImportDialog,
        fileDuplicate: FileDuplicateDialog,
        addAdminApiKey: AddAdminApiKeyDialog,
        addUserApiKey: AddUserApiKeyDialog,
        addSuperAdminApiKey: AddSuperAdminApiKeyDialog,
        addTenantApiKey: AddTenantApiKeyDialog,
        tenantLicense: TenantLicenseDialog,
        tenantOffice: TenantOfficeDialog,
        reissueApiKeyComplete: ReissueApiKeyCompleteDialog,
        updateApiKeyExpireDate: UpdateApiKeyExpireDateDialog,
        addTenant: AddTenantDialog,
        editTenant: UpdateTenantDialog,
    };

    return (
        <>
            {dialogs.map(dialog => {
                const { id, type, props } = dialog;

                const Component = modalMap[type];

                if (!Component) {
                    return null;
                }

                return <Component key={id} open={true} {...props} onClose={dialog.props.onClose} />;
            })}
        </>
    );
}
