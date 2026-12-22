import { useEffect } from 'react';
import { useRouter } from '@/hooks/useRouter';
import { ROUTES } from '@/constants/routes';

export default function Home() {
    const router = useRouter();
    useEffect(() => {
        router.replace(ROUTES.LOGIN);
    }, []);
    return null;
}
