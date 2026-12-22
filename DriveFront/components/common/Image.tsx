import { useState } from 'react';
import type { ComponentProps } from 'react';

export type ImageProps = Omit<ComponentProps<'img'>, 'src' | 'alt' | 'width' | 'height'> & {
    src: string;
    alt: string;
    width?: number;
    height?: number;
    /** 부모(position 지정) 크기를 채운다 */
    fill?: boolean;
    /** 첫 화면에 보이는 큰 이미지 — 미루지 않고 먼저 받는다 */
    priority?: boolean;
};

const FILL_STYLE = { position: 'absolute', inset: 0, width: '100%', height: '100%' } as const;

/** 공용 이미지. 화면에 가까워질 때 받고, 대체 글자는 읽기에 실패했을 때만 보인다 */
export default function Image({ src, alt, fill, priority, style, onError, ...rest }: ImageProps) {
    const [failed, setFailed] = useState(false);
    const inline = /^(data|blob):/.test(src);

    return (
        // loading 은 src 보다 앞에 둔다 — 뒤에 두면 일부 브라우저가 이미 받기 시작한다
        // eslint-disable-next-line @next/next/no-img-element -- 이 컴포넌트가 next/image 를 대신한다
        <img
            loading={priority || inline ? undefined : 'lazy'}
            fetchPriority={priority ? 'high' : undefined}
            decoding="async"
            {...rest}
            alt={alt}
            style={{
                ...(fill && FILL_STYLE),
                ...(!failed && { color: 'transparent' }),
                ...style,
            }}
            onError={e => {
                setFailed(true);
                onError?.(e);
            }}
            src={src || undefined}
        />
    );
}
