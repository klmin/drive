/**
 * 민감정보 — 회사 밖 공유의 확인·차단 응답을 화면 문구로 바꾼다.
 * 판단은 서버가 한다. 화면은 서버가 돌려준 요약(errors)을 보여 주고, 확인하면 pa=true 로 다시 보낼 뿐이다.
 */

/** 지금 내용에서 고위험 민감정보가 발견된 파일 */
export const isHighRiskPii = item => item?.piiLevel === 'HIGH';

// 백엔드 PiiErrorCode
export const PII_SHARE_CONFIRM = 'PII_001';
export const PII_SHARE_BLOCKED = 'PII_002';

/** 요약의 대상 — "명단.xlsx" 또는 "명단.xlsx 외 2개 파일" */
const fileLabel = (finding, t) => {
    const first = finding?.files?.[0] ?? '';
    const others = (finding?.highFiles ?? 0) - 1;
    return others > 0 ? t('pii.share.files', { first, others }) : first;
};

/** 유형별 건수 — "주민등록번호 3건, 계좌번호 1건" */
export const piiCountsText = (counts, t) =>
    Object.entries(counts ?? {})
        .map(([type, count]) => t('pii.share.count', { type: t(`pii.type.${type}`), count }))
        .join(', ');

const typeLabel = (finding, t) => piiCountsText(finding?.counts, t);

/** 상세 패널 부가 설명 — "3쪽에서 처음 발견 · 앞부분만 검사" */
export const piiFindingNote = (pii, t) =>
    [
        pii?.firstPage && t('pii.firstPage', { page: pii.firstPage }),
        pii?.truncated && t('pii.truncated'),
    ]
        .filter(Boolean)
        .join(' · ');

/** 확인 창 본문 */
export const piiShareConfirmMessage = (finding, t) =>
    t(finding?.scope === 'PUBLIC_LINK' ? 'pii.share.confirmPublic' : 'pii.share.confirmExternal', {
        files: fileLabel(finding, t),
        types: typeLabel(finding, t),
    });

/** 차단 안내 */
export const piiShareBlockedMessage = (finding, t) =>
    t('pii.share.blocked', { files: fileLabel(finding, t), types: typeLabel(finding, t) });
