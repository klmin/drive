// tenant-quota.test.mjs 전용 — 용량 상·하한 검사는 단위 환산을 쓰지 않는다(부르면 실패)
export const convertSizeToBytes = () => {
    throw new Error('Unused in capacity validation');
};
