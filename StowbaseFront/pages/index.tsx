import { useEffect } from 'react';
import { useRouter } from '@/shared/hooks/useRouter';
import { ROUTES } from '@/shared/constants/routes';

export default function Home() {
    const router = useRouter();
    useEffect(() => {
        router.replace(ROUTES.LOGIN);
    }, []);
    return null;
}
