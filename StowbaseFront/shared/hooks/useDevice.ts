import { useState, useEffect } from 'react';
import checkDevice from '@/shared/utils/etc';

export type DeviceState = {
    isMobile: boolean;
    isTablet: boolean;
    isTabletOrMobile: boolean;
    isPc: boolean;
};

/** 첫 렌더는 PC 로 보고, 마운트 뒤 실제 기기로 바꾼다 */
const useDevice = (): DeviceState => {
    const [deviceInfo, setDeviceInfo] = useState<DeviceState>({
        isMobile: false,
        isTablet: false,
        isTabletOrMobile: false,
        isPc: true,
    });

    useEffect(() => {
        if (typeof window === 'undefined') return;

        const { isPhone, isTablet } = checkDevice();
        setDeviceInfo({
            isMobile: isPhone,
            isTablet,
            isTabletOrMobile: isPhone || isTablet,
            isPc: !isPhone && !isTablet,
        });
    }, []);

    return deviceInfo;
};

export default useDevice;
