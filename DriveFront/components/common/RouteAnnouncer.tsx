import { useEffect, useState } from 'react';
import Box from '@mui/material/Box';

/** 눈에는 안 보이고 스크린리더에만 읽힌다(display: none 은 읽히지 않는다) */
const visuallyHidden = {
    position: 'absolute',
    width: '1px',
    height: '1px',
    m: '-1px',
    overflow: 'hidden',
    clipPath: 'inset(50%)',
    whiteSpace: 'nowrap',
} as const;

/**
 * 화면을 옮기면 새 화면 제목을 스크린리더에 읽어 준다 — 문서를 새로 열지 않는 이동은 브라우저가 알리지 않는다.
 * 제목은 주소보다 늦게 바뀌므로(PageHead) 제목이 바뀌는 때를 본다. 처음 연 화면은 스크린리더가 스스로 읽는다.
 * 제목이 없는 화면(PageHead 를 쓰지 않는 로그인 오류·비밀번호 재설정 등)과 앞 화면과 제목이 같은 화면은 알리지 않는다.
 */
export default function RouteAnnouncer() {
    const [title, setTitle] = useState('');

    useEffect(() => {
        let announcedPath = window.location.pathname;
        let lastTitle = document.title;
        const observer = new MutationObserver(() => {
            const { title: nextTitle } = document;
            // 이전 화면의 제목이 빠지고 새 제목이 붙기 전에는 비어 있다
            if (!nextTitle || nextTitle === lastTitle) return;
            lastTitle = nextTitle;
            // 같은 화면에서 브랜딩 설정을 받아 제목만 바뀐 경우
            if (window.location.pathname === announcedPath) return;
            announcedPath = window.location.pathname;
            setTitle(nextTitle);
        });
        observer.observe(document.head, { childList: true, subtree: true, characterData: true });
        return () => observer.disconnect();
    }, []);

    return (
        <Box component="p" aria-live="assertive" data-testid="route-announcer" sx={visuallyHidden}>
            {title}
        </Box>
    );
}
