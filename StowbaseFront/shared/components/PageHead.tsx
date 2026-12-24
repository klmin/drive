import { useTranslations } from 'use-intl';
import useBrandingConfig from '@/shared/hooks/useBrandingConfig';

type PageHeadProps = {
    /** 메시지 `meta.{section}` — 탭 제목 문구 */
    section: string;
};

/** 화면별 탭 제목. React 가 title·meta 를 문서 head 로 옮긴다 */
export default function PageHead({ section }: PageHeadProps) {
    const t = useTranslations();
    const { tabTitle, serviceName } = useBrandingConfig();

    return (
        <>
            <title>{t(`meta.${section}`, { tabTitle: tabTitle ?? '' })}</title>
            <meta property="title" content={serviceName ?? undefined} />
        </>
    );
}
