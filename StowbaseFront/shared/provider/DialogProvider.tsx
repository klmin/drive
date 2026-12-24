import { createContext, useContext, useState, type ComponentType, type ReactNode } from 'react';

/** 다이얼로그마다 다른 props — 다이얼로그 컴포넌트를 옮길 때(3단계) 종류별로 좁힌다 */
export type DialogProps = Record<string, unknown> & {
    /** 확인 버튼 동작 — 끝나면 true 로 닫히고, 던지면 false 로 닫힌 뒤 다시 던진다 */
    onClick?: () => unknown;
    files?: unknown[];
    folders?: unknown[];
};

export type Dialog = { id: number; type: string; props: DialogProps };

type DialogContextValue = {
    /**
     * 다이얼로그를 열고 닫힐 때까지 기다린다. 확인 true, 닫기 false, 선택형(onSelect)은 고른 값.
     * 업로드(uploadFiles)는 이미 열려 있으면 파일을 합치고 바로 true.
     */
    openDialog: (type: string, props?: DialogProps) => Promise<unknown>;
    closeDialog: (id: number) => void;
};

const DialogContext = createContext<DialogContextValue | null>(null);

export const useDialog = (): DialogContextValue => {
    const context = useContext(DialogContext);
    if (!context) throw new Error('useDialog must be used within DialogProvider');
    return context;
};

export type DialogsProps = { dialogs: Dialog[]; onClose: (id: number) => void };

type DialogProviderProps = {
    children: ReactNode;
    /** 열린 다이얼로그를 그리는 컴포넌트 — 모든 기능의 다이얼로그를 알아야 해서 app 이 넘긴다 */
    Dialogs: ComponentType<DialogsProps>;
};

export const DialogProvider = ({ children, Dialogs }: DialogProviderProps) => {
    const [dialogs, setDialogs] = useState<Dialog[]>([]);

    const openDialog: DialogContextValue['openDialog'] = (type, props = {}) => {
        // 👇 함수 전체를 Promise로 감싸서 await가 가능하도록 합니다.
        return new Promise(resolve => {
            setDialogs(prevDialogs => {
                // --- 1. 'uploadFiles' 타입 특별 처리 (기존 로직 유지) ---
                if (type === 'uploadFiles') {
                    const existingDialogIndex = prevDialogs.findIndex(
                        d => d.type === 'uploadFiles'
                    );

                    if (existingDialogIndex !== -1) {
                        const updatedDialogs = [...prevDialogs];
                        const existingDialog = updatedDialogs[existingDialogIndex];

                        // 기존 props와 새 props를 병합
                        const newProps = {
                            ...existingDialog.props,
                            ...props,
                            files: [...(existingDialog.props.files || []), ...(props.files || [])],
                            folders: [
                                ...(existingDialog.props.folders || []),
                                ...(props.folders || []),
                            ],
                        };
                        updatedDialogs[existingDialogIndex] = {
                            ...existingDialog,
                            props: newProps,
                        };

                        // uploadFiles는 기다릴 필요가 없으므로 즉시 resolve하고, 수정된 배열을 반환
                        resolve(true);
                        return updatedDialogs;
                    }
                }

                const id = Date.now();
                const dialogProps: DialogProps = {
                    ...props,
                    onClose: () => {
                        closeDialog(id);
                        resolve(false);
                    },
                    onConfirm: async () => {
                        try {
                            if (props.onClick) {
                                await props.onClick();
                            }
                            resolve(true);
                        } catch (err) {
                            console.error('Dialog confirm error:', err);
                            resolve(false);
                            throw err;
                        } finally {
                            closeDialog(id);
                        }
                    },
                    onSelect: (choice: unknown) => {
                        resolve(choice);
                        closeDialog(id);
                    },
                };

                // 새로 생성된 다이얼로그를 배열에 추가
                return [...prevDialogs, { id, type, props: dialogProps }];
            });
        });
    };

    const closeDialog = (id: number) => {
        setDialogs(prevDialogs => prevDialogs.filter(dialog => dialog.id !== id));
    };

    const value = { openDialog, closeDialog };

    return (
        <DialogContext.Provider value={value}>
            {children}
            <Dialogs dialogs={dialogs} onClose={closeDialog} />
        </DialogContext.Provider>
    );
};
