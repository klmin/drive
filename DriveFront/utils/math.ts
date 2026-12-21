export function numberFormat(number: number | string | null | undefined): string | undefined {
    if (!number && number !== 0) return;
    const sNumber = typeof number === 'string' ? number : number.toString();
    const [top, bottom] = sNumber.split('.');
    const newTop = top.replace(/(\d)(?=(\d{3})+(?!\d))/g, '$1,');
    return bottom ? `${newTop}.${bottom}` : newTop;
}

const UNIT_DIVISORS: Record<string, number> = {
    GB: 1024 ** 3,
    MB: 1024 ** 2,
    KB: 1024,
    B: 1,
};

// 관리자 > 사용자 수정 - 스토리지 용량 제한 시 unit(GB), decimals(3) 옵션 사용
export default function convertBytesToReadableSize(
    bytes: number,
    unit?: string | null,
    decimals?: number
): string {
    const formatFloat = (value: number) => {
        if (decimals !== undefined) return value.toFixed(decimals);
        return value % 1 === 0 ? value.toFixed(0) : value.toFixed(2);
    };

    if (unit && UNIT_DIVISORS[unit]) {
        return `${formatFloat(bytes / UNIT_DIVISORS[unit])} ${unit}`;
    }

    const autoUnit =
        Object.entries(UNIT_DIVISORS).find(([, divisor]) => bytes >= divisor)?.[0] ?? 'B';
    return `${formatFloat(bytes / UNIT_DIVISORS[autoUnit])} ${autoUnit}`;
}

export function convertGBtoBytes(gb: string | number | null | undefined): number {
    if (!gb || isNaN(Number(gb))) return 0;
    return Math.floor(parseFloat(String(gb)) * 1024 ** 3);
}

/** 지정 단위(GB, MB, KB, B) 값을 바이트로 변환 */
export function convertSizeToBytes(
    value: string | number | null | undefined,
    unit: string
): number {
    if (!value || isNaN(Number(value)) || !UNIT_DIVISORS[unit]) return 0;
    return Math.floor(parseFloat(String(value)) * UNIT_DIVISORS[unit]);
}
