import palette from '@/shared/theme/palette';
import type { Schemas } from '@/types/api';

const STYLE = {
    DELETED: { background: palette.status_error_bg, textDecoration: 'line-through' },
    INSERTED: { background: palette.tone_green_bg, textDecoration: 'none' },
} as const;

/** 바뀐 글 조각 — 더해진 글은 초록, 지워진 글은 빨강 취소선 */
export default function ChangeText({ segment }: { segment: Schemas['VersionTextSegment'] }) {
    if (segment.type === 'EQUAL') return <>{segment.text}</>;
    const Tag = segment.type === 'DELETED' ? 'del' : 'ins';
    return <Tag style={STYLE[segment.type]}>{segment.text}</Tag>;
}
