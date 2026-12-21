'use client';

import { useEffect } from 'react';

const setImagesDraggableFalse = (container: ParentNode) => {
    const images = container.querySelectorAll('img');
    images.forEach(img => {
        if (!img.hasAttribute('draggable')) {
            img.draggable = false;
        }
    });
};

export default function DraggableImageBlocker(): null {
    useEffect(() => {
        setImagesDraggableFalse(document);

        const observer = new MutationObserver(mutations => {
            mutations.forEach(mutation => {
                if (mutation.addedNodes.length > 0) {
                    mutation.addedNodes.forEach(node => {
                        if (node.nodeType === Node.ELEMENT_NODE) {
                            setImagesDraggableFalse(node as Element);
                        }
                    });
                }
            });
        });

        observer.observe(document.body, {
            childList: true,
            subtree: true,
        });

        return () => observer.disconnect();
    }, []);

    return null;
}
