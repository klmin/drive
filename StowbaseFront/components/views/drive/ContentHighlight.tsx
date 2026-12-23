import { Typography } from '@mui/material';

const ENTITIES: Record<string, string> = {
    '&amp;': '&',
    '&lt;': '<',
    '&gt;': '>',
    '&quot;': '"',
    '&#x27;': "'",
    '&#39;': "'",
    '&#x2F;': '/',
};
const decode = (text: string) =>
    text.replace(/&(amp|lt|gt|quot|#x27|#39|#x2F);/g, entity => ENTITIES[entity]);

/**
 * 전체 검색 본문 하이라이트 — 서버가 본문을 HTML 이스케이프하고 맞은 낱말만 <em> 으로 감싸 준다.
 * HTML 로 넣지 않고(<em> 외 태그가 끼어들 여지 없음) 조각으로 나눠 텍스트 노드로 그린다.
 */
type ContentHighlightProps = {
    /** 서버가 HTML 이스케이프하고 맞은 낱말만 `<em>` 으로 감싼 본문 조각 */
    text: string;
};

export default function ContentHighlight({ text }: ContentHighlightProps) {
    const parts = text.split(/(<em>.*?<\/em>)/g).filter(Boolean);
    return (
        <Typography
            variant="body9"
            color="text_60"
            noWrap
            component="p"
            title={decode(text.replace(/<\/?em>/g, ''))}
        >
            {parts.map((part, i) =>
                part.startsWith('<em>') ? (
                    <Typography
                        key={i}
                        component="mark"
                        variant="body9"
                        color="text_80"
                        sx={{ bgcolor: 'transparent', fontWeight: 700 }}
                    >
                        {decode(part.slice(4, -5))}
                    </Typography>
                ) : (
                    decode(part)
                )
            )}
        </Typography>
    );
}
