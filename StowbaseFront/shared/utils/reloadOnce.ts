const KEY = 'page-reload';

/**
 * 현재 주소를 새로 읽는다. 같은 주소는 `clearReload` 전까지 한 번만 — 계속 실패할 때 되풀이하지 않는다.
 * @returns 새로 읽기 시작했으면 true
 */
export function reloadOnce(): boolean {
    try {
        if (sessionStorage.getItem(KEY) === window.location.href) return false;
        sessionStorage.setItem(KEY, window.location.href);
    } catch {
        return false; // 저장소가 막혀 있으면 횟수를 셀 수 없다
    }
    window.location.reload();
    return true;
}

export function clearReload(): void {
    try {
        sessionStorage.removeItem(KEY);
    } catch {
        // 저장소가 막혀 있으면 남은 기록도 없다
    }
}
