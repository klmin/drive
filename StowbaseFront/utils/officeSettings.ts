export const OFFICE_SETTINGS_PATH = 'admins/system-config/office';

/** 서버 검사와 같은 기준 */
export const OFFICE_SIGNING_KEY_MIN_LENGTH = 32;
export const OFFICE_ADAPTER_PATTERN = /^[A-Za-z0-9][A-Za-z0-9_-]{0,127}$/;
const OFFICE_DOMAIN_PATTERN = /^https?:\/\/\S+$/i;

/** 오피스 설정 폼 값 */
export type OfficeSettingsValues = {
    /** 서버 값을 그대로 담으면 null 도 온다(등록된 테넌트 수정) */
    officeConnectionType: 'none' | 'onPremise' | string | null;
    officeDomain: string;
    officeAuthMode?: 'ticket' | 'legacy' | string | null;
    officeTicketServiceToken?: string | null;
    officeHttpStorageAdapterName?: string | null;
    officeHttpStorageRequestJwtSecret?: string | null;
};

type OfficeField =
    | 'officeDomain'
    | 'officeTicketServiceToken'
    | 'officeHttpStorageAdapterName'
    | 'officeHttpStorageRequestJwtSecret';

export type OfficeSettingsErrors = Partial<Record<OfficeField, 'required' | 'invalid'>>;

/**
 * 필드별 입력 오류. 'required' 는 비어 있음, 'invalid' 는 형식 오류. 빈 객체면 저장 가능.
 */
export const officeSettingsErrors = (values: OfficeSettingsValues): OfficeSettingsErrors => {
    if (values.officeConnectionType !== 'onPremise') return {};
    const errors: OfficeSettingsErrors = {};
    const domain = values.officeDomain?.trim() || '';
    if (!domain) errors.officeDomain = 'required';
    else if (!OFFICE_DOMAIN_PATTERN.test(domain)) errors.officeDomain = 'invalid';
    if (values.officeAuthMode === 'ticket' && !values.officeTicketServiceToken?.trim()) {
        errors.officeTicketServiceToken = 'required';
    }
    const adapter = values.officeHttpStorageAdapterName?.trim() || '';
    if (!adapter) errors.officeHttpStorageAdapterName = 'required';
    else if (!OFFICE_ADAPTER_PATTERN.test(adapter)) errors.officeHttpStorageAdapterName = 'invalid';
    const secret = values.officeHttpStorageRequestJwtSecret || '';
    if (!secret) errors.officeHttpStorageRequestJwtSecret = 'required';
    else if (secret.length < OFFICE_SIGNING_KEY_MIN_LENGTH) {
        errors.officeHttpStorageRequestJwtSecret = 'invalid';
    }
    return errors;
};

export const officeSettingsPayload = (values: OfficeSettingsValues) =>
    values.officeConnectionType === 'none'
        ? { officeConnectionType: 'none' }
        : {
              officeConnectionType: 'onPremise',
              officeDomain: values.officeDomain.trim(),
              officeAuthMode: values.officeAuthMode,
              officeHttpStorageAdapterName:
                  values.officeHttpStorageAdapterName?.trim() || undefined,
              officeHttpStorageRequestJwtSecret: values.officeHttpStorageRequestJwtSecret,
              ...(values.officeAuthMode === 'ticket'
                  ? { officeTicketServiceToken: values.officeTicketServiceToken }
                  : {}),
          };
