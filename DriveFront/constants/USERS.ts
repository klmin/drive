/** 계정 상태 표시 — type 은 해당 상태값 */
export type UserKind = { name: string; label: string; src: string; type: string[] };

const USERS: UserKind[] = [
    {
        name: 'active',
        label: '활성화',
        src: '/admin/common/icon-user-ic-user-active-24.svg',
        type: ['ACTIVE'],
    },
    {
        name: 'inactive',
        label: '비활성화',
        src: '/admin/common/icon-user-ic-user-inactive-24.svg',
        type: ['INACTIVE'],
    },
    {
        name: 'pendingDelete',
        label: '비활성화',
        src: '/admin/common/icon-user-ic-user-pending-delete-24.svg',
        type: ['PENDING_DELETE'],
    },
];

export const getUserByUserType = (status: string | null | undefined): UserKind | undefined => {
    if (status === undefined || status === null) return;
    const user = USERS.find(f => Array.isArray(f.type) && f.type.some(t => t === status));
    return user || USERS[0];
};
