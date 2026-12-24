import { useEffect, useState } from 'react';
import { useRouteError } from 'react-router';
import { PageLoadError } from '@/shared/routing/pages';
import { reloadOnce } from '@/shared/utils/reloadOnce';

/** 화면을 그리다 난 오류. 배포 뒤 옛 화면 파일이 없어진 것이면 이동한 주소를 한 번 새로 읽는다 */
export default function RouteError() {
    const error = useRouteError();
    const [failed, setFailed] = useState<unknown>();

    useEffect(() => {
        if (error instanceof PageLoadError && reloadOnce()) return;
        console.error(error);
        setFailed(error);
    }, [error]);

    return failed === error ? (
        <p>Application error: a client-side exception has occurred.</p>
    ) : null;
}
