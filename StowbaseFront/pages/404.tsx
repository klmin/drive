import { useEffect } from 'react';
import { useRouter } from '@/shared/hooks/useRouter';
import { ROUTES } from '@/shared/constants/routes';

export default function NotFound() {
    const router = useRouter();

    useEffect(() => {
        router.replace(ROUTES.ERROR_PAGE);
    }, []);

    return null;
}
