import { useCallback, useRef, useEffect } from 'react';
import type { DragEvent, ReactNode } from 'react';
import { Box } from '@mui/material';

/** 끌어다 놓은 폴더 — path 는 놓은 위치 기준 상대 경로 */
export type DroppedFolder = { name: string; path: string; type: 'folder' };

export type DroppedItems = { files: File[]; folders: DroppedFolder[] };

const isFileEntry = (entry: FileSystemEntry): entry is FileSystemFileEntry => entry.isFile;
const isDirectoryEntry = (entry: FileSystemEntry): entry is FileSystemDirectoryEntry =>
    entry.isDirectory;

const traverseFileTree = (
    entry: FileSystemEntry,
    path: string,
    files: File[],
    folders: DroppedFolder[]
) => {
    return new Promise<void>(resolve => {
        path = path || '';
        if (isFileEntry(entry)) {
            entry.file(file => {
                const newFile = new File([file], file.name, {
                    type: file.type,
                    lastModified: file.lastModified,
                });

                Object.defineProperty(newFile, 'webkitRelativePath', {
                    value: path + file.name,
                    writable: true,
                    configurable: true,
                });

                files.push(newFile);
                resolve();
            });
        } else if (isDirectoryEntry(entry)) {
            const dirReader = entry.createReader();
            const fullPath = path + entry.name;
            folders.push({ name: entry.name, path: fullPath, type: 'folder' });

            const readAllEntries = () => {
                dirReader.readEntries(entries => {
                    if (entries.length === 0) {
                        resolve();
                    } else {
                        Promise.all(
                            entries.map(childEntry =>
                                traverseFileTree(childEntry, fullPath + '/', files, folders)
                            )
                        ).then(readAllEntries);
                    }
                });
            };
            readAllEntries();
        }
    });
};

type FileDropZoneProps = {
    onFilesDropped: (dropped: DroppedItems) => unknown;
    children?: ReactNode;
    /** 호출처가 넘기지만 이 컴포넌트는 읽지 않는다(드롭 영역 표시는 UploadBox 가 한다) */
    isDragActive?: boolean;
    setIsDragActive: (active: boolean) => void;
};

export default function FileDropZone({
    onFilesDropped,
    children,
    setIsDragActive,
}: FileDropZoneProps) {
    const dragCounter = useRef(0);

    const handleDragEnter = (e: DragEvent<HTMLDivElement>) => {
        e.preventDefault();
        e.stopPropagation();
        if (!e.dataTransfer.types.includes('Files')) {
            return;
        }

        dragCounter.current++;
        if (dragCounter.current === 1) {
            setIsDragActive(true);
        }
    };

    const handleDragLeave = (e: DragEvent<HTMLDivElement>) => {
        e.preventDefault();
        e.stopPropagation();
        if (!e.dataTransfer.types.includes('Files')) {
            return;
        }
        dragCounter.current--;
        if (dragCounter.current === 0) {
            setIsDragActive(false);
        }
    };

    const handleDragOver = (e: DragEvent<HTMLDivElement>) => {
        e.preventDefault();
        e.stopPropagation();
        if (!e.dataTransfer.types.includes('Files')) {
            return;
        }
    };

    const handleDrop = useCallback(
        async (e: DragEvent<HTMLDivElement>) => {
            e.preventDefault();
            e.stopPropagation();
            if (!e.dataTransfer.types.includes('Files')) return;

            setIsDragActive(false);
            dragCounter.current = 0;

            const items = e.dataTransfer.items;
            const files: File[] = [];
            const folders: DroppedFolder[] = [];
            const promises: Promise<void>[] = [];

            if (items && items.length) {
                for (let i = 0; i < items.length; i++) {
                    const entry = items[i].webkitGetAsEntry();
                    if (entry) {
                        promises.push(traverseFileTree(entry, '', files, folders));
                    }
                }
                await Promise.all(promises);

                onFilesDropped({ files, folders });
            }
        },
        [onFilesDropped]
    );

    useEffect(() => {
        const handleDragEnd = () => {
            dragCounter.current = 0;
            setIsDragActive(false);
        };

        window.addEventListener('drop', handleDragEnd);
        window.addEventListener('dragend', handleDragEnd);

        return () => {
            window.removeEventListener('drop', handleDragEnd);
            window.removeEventListener('dragend', handleDragEnd);
        };
    }, []);

    return (
        <Box
            sx={{
                display: 'flex',
                flexDirection: 'column',
                alignItems: 'center',
                width: '100%',
            }}
            // style={dropzoneStyle}
            onDragEnter={handleDragEnter}
            onDragLeave={handleDragLeave}
            onDragOver={handleDragOver}
            onDrop={handleDrop}
        >
            {children}
        </Box>
    );
}
