import { useState, useEffect, useCallback } from 'react';

/** 화면에 파일을 끌어오기 시작하면(dragenter) onDrop 을 부른다 — 업로드 영역을 띄우는 신호 */
export default function useDragDrop({ onDrop }: { onDrop: () => void }): {
    isDraggingOver: boolean;
} {
    const [isDraggingOver] = useState(false);

    const handleDragEnter = useCallback((e: DragEvent) => {
        e.preventDefault();
        e.stopPropagation();
        onDrop();
    }, []);

    useEffect(() => {
        const dropZone = document.body;
        if (!dropZone) return;

        dropZone.addEventListener('dragenter', handleDragEnter);

        return () => {
            dropZone.removeEventListener('dragenter', handleDragEnter);
        };
    }, [handleDragEnter]);

    return { isDraggingOver };
}
