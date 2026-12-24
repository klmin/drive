import {
    createContext,
    useCallback,
    useContext,
    useEffect,
    useRef,
    useState,
    type ReactNode,
} from 'react';
import type { ResourceItem } from '@/types/resource';

export type ClipboardState = { mode: 'copy'; items: ResourceItem[] };

type ClipboardContextValue = {
    clipboard: ClipboardState;
    setClipboard: (next: ClipboardState | ((prev: ClipboardState) => ClipboardState)) => void;
    /** 렌더를 기다리지 않고 최신 값을 읽는다(붙여넣기 단축키) */
    getClipboard: () => ClipboardState;
    clearClipboard: () => void;
};

const STORAGE_KEY = 'appClipboard';

const ClipboardContext = createContext<ClipboardContextValue | null>(null);

export function ClipboardProvider({ children }: { children: ReactNode }) {
    const ref = useRef<ClipboardState>({ mode: 'copy', items: [] });
    const [clipboard, setClipboardState] = useState<ClipboardState>(ref.current);

    const setClipboard = useCallback<ClipboardContextValue['setClipboard']>(next => {
        ref.current = typeof next === 'function' ? next(ref.current) : next;
        setClipboardState(ref.current);
        try {
            sessionStorage.setItem(STORAGE_KEY, JSON.stringify(ref.current));
        } catch {}
    }, []);

    const getClipboard = useCallback(() => ref.current, []);

    const clearClipboard = useCallback(
        () => setClipboard({ mode: 'copy', items: [] }),
        [setClipboard]
    );

    useEffect(() => {
        const saved = sessionStorage.getItem(STORAGE_KEY);
        if (saved) {
            try {
                ref.current = JSON.parse(saved) as ClipboardState;
                setClipboardState(ref.current);
            } catch {}
        }
    }, []);

    return (
        <ClipboardContext.Provider
            value={{ clipboard, setClipboard, getClipboard, clearClipboard }}
        >
            {children}
        </ClipboardContext.Provider>
    );
}

export function useClipboard(): ClipboardContextValue {
    const ctx = useContext(ClipboardContext);
    if (!ctx) throw new Error('useClipboard must be used within ClipboardProvider');
    return ctx;
}
