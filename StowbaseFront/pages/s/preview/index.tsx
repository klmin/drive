import { useEffect, useState } from 'react';
import { useRouter } from '@/hooks/useRouter';
import { getResourceDetail } from '@/apis/resourceApi';
import PreviewDialog from '@/components/common/dialog/PreviewDialog';
import { getItemExt, isOfficePreviewable, isIntellectFile } from '@/constants/FILES';
import { getOfficeEditUrl, getOfficeViewUrl } from '@/apis/webOfficeApi';
import type { OfficeItem } from '@/apis/webOfficeApi';
import type { Schemas } from '@/types/api';
import { getIntellectUrl } from '@/apis/intellectApi';
import { useUser } from '@/context/UserContext';
import PageHead from '@/components/common/PageHead';

type ResourceDetail = Schemas['ResourceDetailResponse'];

/** 오피스로 열 수 있게 번호가 있는 상세만 넘긴다 */
const toOfficeItem = (detail: ResourceDetail): OfficeItem | null =>
    detail.resourceSeq != null ? { ...detail, resourceSeq: detail.resourceSeq } : null;

const queryText = (value: string | string[] | undefined) =>
    typeof value === 'string' ? value : undefined;

export default function SharePreview() {
    const router = useRouter();
    const user = useUser();
    const [previewItem, setPreviewItem] = useState<ResourceDetail | null>(null);

    useEffect(() => {
        if (!router.isReady) return;
        const rs = queryText(router.query.rs);
        const ss = queryText(router.query.ss);
        if (!rs) return;

        (async () => {
            const data = await getResourceDetail(rs, { ss });
            if (!data) return;

            const ext = getItemExt(data);
            if (isOfficePreviewable(ext) || isIntellectFile(ext)) {
                let url: string | undefined;
                if (isIntellectFile(ext)) {
                    url = await getIntellectUrl(data, user, data.canEdit ? undefined : 'ro');
                } else {
                    const item = toOfficeItem(data);
                    url = data.canEdit
                        ? await getOfficeEditUrl(item, user)
                        : await getOfficeViewUrl(item, user); // 편집 권한이 없는 공유 문서는 Viewer로 엽니다.
                }
                if (url) {
                    window.open(url, '_self');
                    return;
                }
            }

            setPreviewItem(data);
        })();
    }, [router.isReady, router.query.rs]);

    return (
        <>
            <PageHead section="preview" />
            {previewItem && (
                <PreviewDialog
                    onClose={() => {}}
                    hideClose={true}
                    previewItem={previewItem}
                    user={user}
                />
            )}
        </>
    );
}
