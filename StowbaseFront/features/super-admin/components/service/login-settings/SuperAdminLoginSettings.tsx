import {
    Box,
    Divider,
    FormControl,
    FormControlLabel,
    RadioGroup,
    Stack,
    Typography,
} from '@mui/material';
import palette from '@/shared/theme/palette';
import { useCallback, useEffect, useState } from 'react';
import type { ChangeEvent } from 'react';
import api from '@/shared/utils/api';
import { useTranslations } from 'use-intl';
import { emptyCheck } from '@/shared/utils/userUtils';
import { safeExternalUrl } from '@/shared/utils/safeRedirect';
import StyledButton from '@/shared/components/button/StyledButton';
import { useDialog } from '@/shared/provider/DialogProvider';
import { useSnackbarContext } from '@/shared/provider/SnackbarProvider';
import StyledRadioButton from '@/shared/components/button/StyledRadioButton';
import SuperAdminJwtSettings from './SuperAdminJwtSettings';
import SuperAdminOidcSettings from './SuperAdminOidcSettings';
import { isApiError } from '@/shared/utils/apiResponse';
import type { Schemas } from '@/types/api';
import type { JwtForm } from '@/shared/components/login-settings/JwtSettings';
import type { OidcProviderItem } from '@/shared/components/login-settings/oidcProvider';

type LoginType = NonNullable<Schemas['SuperAdminLoginSettingResponse']['loginType']>;

const LOGIN_TYPES: readonly LoginType[] = ['local', 'oidc', 'jwt'];

/** 적용 범위 — global: 전체 적용, tenant: 개별 적용 */
type Scope = 'global' | 'tenant';

const SCOPES: readonly Scope[] = ['global', 'tenant'];

/** 응답 configs 한 칸 — 로그인 방식에 따라 JWT·OIDC 중 하나라 양쪽 필드를 모두 선택으로 읽는다 */
type ProviderConfigFields = Partial<Schemas['JwtConfigResponse']> &
    Partial<Schemas['OidcConfigResponse']>;

type InitialSettings = {
    scope: Scope;
    loginType: LoginType | null;
    formData: JwtForm;
    oidcProviders: OidcProviderItem[];
};

const INITIAL_FORM: JwtForm = {
    redirectUri: '',
    ssoProviderSeq: '',
    displayName: '',
    status: '',
    issuer: '',
    audience: '',
    keySourceType: 'public_key',
    publicKey: '',
    jwksUri: '',
    emailClaimName: '',
    errorRedirectUrl: '',
};

const radioSx = {
    color: palette.divider_12,
    '&.Mui-checked': {
        color: palette.text_80,
    },
    p: '8px',
};

export default function SuperAdminLoginSettings() {
    const t = useTranslations();
    const { openDialog } = useDialog();
    const { showSnackbar } = useSnackbarContext();

    const [loginType, setLoginType] = useState<LoginType | null>(null);
    const [savedLoginType, setSavedLoginType] = useState<LoginType | null>(null);
    const [formData, setFormData] = useState<JwtForm>(INITIAL_FORM);
    const [oidcProviders, setOidcProviders] = useState<OidcProviderItem[]>([]);
    const [isDisabled, setIsDisabled] = useState(true);
    const [scope, setScope] = useState<Scope | null>(null); // 적용 상태 global: 전체 적용, tenant: 개별 적용
    const [initialSettings, setInitialSettings] = useState<InitialSettings | null>(null); // 조회 시점 값 (변경 여부 비교용)

    const [errorMessageDisplayName, setErrorMessageDisplayName] = useState('');
    const [errorMessageIssuer, setErrorMessageIssuer] = useState('');
    const [errorMessagePublicKey, setErrorMessagePublicKey] = useState('');
    const [errorMessageJwksUri, setErrorMessageJwksUri] = useState('');
    const [errorMessageErrorRedirectUrl, setErrorMessageErrorRedirectUrl] = useState('');

    const isJwt = () => loginType === 'jwt';
    const isOidc = () => loginType === 'oidc';

    const getLoginSettingInfo = async () => {
        const res = await api.Get<Schemas['ApiResponseSuperAdminLoginSettingResponse']>(
            'super-admin/login-settings',
            {}
        );
        if (!isApiError(res) && res?.data?.code === 200) {
            const data = res?.data?.data;
            const resolvedScope: Scope = data?.isEnforced ? 'global' : 'tenant';
            setLoginType(data?.loginType ?? null);
            setSavedLoginType(data?.loginType ?? null);
            setScope(resolvedScope);

            let resolvedFormData = INITIAL_FORM;
            let resolvedOidcProviders: OidcProviderItem[] = [];

            if (data?.loginType === 'jwt') {
                const configs: ProviderConfigFields | undefined = data?.configs?.[0];
                resolvedFormData = {
                    ssoProviderSeq: configs?.ssoProviderSeq,
                    displayName: configs?.displayName ?? '',
                    status: configs?.status,
                    issuer: configs?.issuer ?? '',
                    audience: configs?.audience ?? '',
                    keySourceType: configs?.keySourceType ?? 'public_key',
                    publicKey: configs?.publicKey ?? '',
                    jwksUri: configs?.jwksUri ?? '',
                    emailClaimName: configs?.emailClaimName ?? '',
                    errorRedirectUrl: configs?.errorRedirectUrl ?? '',
                };
                setFormData(resolvedFormData);
            } else if (data?.loginType === 'oidc') {
                resolvedOidcProviders = (data?.configs ?? []).map((c: ProviderConfigFields) => ({
                    ssoProviderSeq: c.ssoProviderSeq ?? null,
                    displayName: c.displayName ?? '',
                    status: c.status ?? null,
                    issuerUrl: c.issuerUrl ?? '',
                    clientId: c.clientId ?? '',
                    clientSecret: c.clientSecret ?? '',
                    scopes: c.scopes ?? '',
                    allowIdpInitiated: c.allowIdpInitiated ?? false,
                    registerDate: c.registerDate ?? '',
                }));
                setOidcProviders(resolvedOidcProviders);
            }

            setInitialSettings({
                scope: resolvedScope,
                loginType: data?.loginType ?? null,
                formData: resolvedFormData,
                oidcProviders: resolvedOidcProviders,
            });
        }
    };

    const getProviderConfig = async (scope: Scope, loginType: LoginType) => {
        const res = await api.Get<Schemas['ApiResponseSuperAdminLoginSettingResponse']>(
            'super-admin/login-settings',
            { params: { s: scope, l: loginType } }
        );
        if (isApiError(res) || res?.data?.code !== 200) return;

        const data = res?.data?.data;
        setScope(scope);
        setLoginType(loginType);

        if (loginType === 'jwt') {
            const configs: ProviderConfigFields | undefined = data?.configs?.[0];
            setFormData({
                ssoProviderSeq: configs?.ssoProviderSeq,
                displayName: configs?.displayName ?? '',
                status: configs?.status,
                issuer: configs?.issuer ?? '',
                audience: configs?.audience ?? '',
                keySourceType: configs?.keySourceType ?? 'public_key',
                publicKey: configs?.publicKey ?? '',
                jwksUri: configs?.jwksUri ?? '',
                emailClaimName: configs?.emailClaimName ?? '',
                errorRedirectUrl: configs?.errorRedirectUrl ?? '',
            });
        } else if (loginType === 'oidc') {
            setOidcProviders(
                (data?.configs ?? []).map((c: ProviderConfigFields) => ({
                    ssoProviderSeq: c.ssoProviderSeq ?? null,
                    displayName: c.displayName ?? '',
                    status: c.status ?? null,
                    issuerUrl: c.issuerUrl ?? '',
                    clientId: c.clientId ?? '',
                    clientSecret: c.clientSecret ?? '',
                    scopes: c.scopes ?? '',
                    allowIdpInitiated: c.allowIdpInitiated ?? false,
                    registerDate: c.registerDate ?? '',
                }))
            );
        }
    };

    const handleScopeChange = (e: ChangeEvent<HTMLInputElement>) => {
        // 라디오 값은 SCOPES 중 하나다
        const newScope = SCOPES.find(scope => scope === e.target.value);
        if (!newScope) return;
        const isGlobal = newScope === 'global';
        openDialog('alert', {
            title: t(
                isGlobal
                    ? 'superAdmin.featureSetting.globalConfirmDialog.title'
                    : 'superAdmin.featureSetting.individualConfirmDialog.title'
            ),
            description: t(
                isGlobal
                    ? 'superAdmin.featureSetting.globalConfirmDialog.desc'
                    : 'superAdmin.featureSetting.individualConfirmDialog.desc'
            ),
            buttonName: t('common.button.confirm'),
            onClick: async () => {
                getProviderConfig(newScope, 'local');
            },
        });
    };

    const handleLoginTypeChange = (event: ChangeEvent<HTMLInputElement>) => {
        // 라디오 값은 LOGIN_TYPES 중 하나다
        const next = LOGIN_TYPES.find(type => type === event.target.value);
        if (!next) return;
        getProviderConfig('global', next);
    };

    const buildLocalPayload = () => ({ l: 'local', ie: true });

    const buildJwtPayload = () => ({
        l: 'jwt',
        ie: true,
        ps: [
            {
                ssoProviderSeq: formData.ssoProviderSeq || null,
                displayName: formData.displayName,
                config: {
                    type: 'jwt',
                    issuer: formData.issuer,
                    audience: formData.audience || null,
                    keySourceType: formData.keySourceType,
                    publicKey: formData.keySourceType === 'public_key' ? formData.publicKey : null,
                    jwksUri: formData.keySourceType === 'jwks' ? formData.jwksUri : null,
                    emailClaimName: formData.emailClaimName || null,
                    errorRedirectUrl: formData.errorRedirectUrl.trim() || null,
                },
            },
        ],
    });

    const buildOidcPayload = () => ({
        l: 'oidc',
        ie: true,
        ps: oidcProviders.map(p => ({
            ssoProviderSeq: p.ssoProviderSeq || null,
            displayName: p.displayName,
            status: p.status,
            config: {
                type: 'oidc',
                issuerUrl: p.issuerUrl,
                clientId: p.clientId,
                clientSecret: p.clientSecret || null,
            },
        })),
    });

    const saveLoginSettings = async () => {
        const payload =
            scope !== 'global'
                ? { ie: false }
                : isJwt()
                  ? buildJwtPayload()
                  : isOidc()
                    ? buildOidcPayload()
                    : buildLocalPayload();

        const res = await api.Put<Schemas['ApiResponseVoid']>(
            'super-admin/login-settings',
            payload
        );
        if (!isApiError(res) && res?.data?.code === 200) {
            getLoginSettingInfo();
            showSnackbar(t('adminSetting.save.success'), 'success');
        } else {
            showSnackbar(t('adminSetting.save.fail'), 'error');
        }
    };

    const handleSave = useCallback(() => {
        if (scope !== 'global') {
            openDialog('alert', {
                title: t('common.saveConfirmDialog.title'),
                buttonName: t('common.button.save'),
                onClick: saveLoginSettings,
            });
            return;
        }
        openDialog('alert', {
            title: isJwt()
                ? t('adminLoginSettingSaveConfirmDialog.jwtTitle')
                : isOidc()
                  ? t('admin.loginSetting.oidcConfirmDialog.title')
                  : t('adminLoginSettingSaveConfirmDialog.localTitle'),
            description: isJwt()
                ? t('adminLoginSettingSaveConfirmDialog.jwtDesc')
                : isOidc()
                  ? t('admin.loginSetting.oidcConfirmDialog.desc')
                  : t('adminLoginSettingSaveConfirmDialog.localDesc'),
            buttonName: t('common.button.change'),
            onClick: saveLoginSettings,
        });
    }, [scope, loginType, formData, oidcProviders]);

    const handleChange = (e: ChangeEvent<HTMLInputElement | HTMLTextAreaElement>) => {
        const { name, value } = e.target;
        setFormData(prev => ({ ...prev, [name]: value }));
        try {
            if (name === 'displayName') {
                emptyCheck(value, t);
                setErrorMessageDisplayName('');
            }
            if (name === 'issuer') {
                emptyCheck(value, t);
                setErrorMessageIssuer('');
            }
            if (name === 'publicKey') {
                emptyCheck(value, t);
                setErrorMessagePublicKey('');
            }
            if (name === 'jwksUri') {
                emptyCheck(value, t);
                setErrorMessageJwksUri('');
            }
            if (name === 'errorRedirectUrl') {
                emptyCheck(value, t);
                // 서버도 http·https 절대 URL 만 받는다 — 저장 전에 필드에서 알린다
                if (!safeExternalUrl(value.trim()))
                    throw new Error(t('adminLogin.jwt.errorRedirectUrlInvalid'));
                setErrorMessageErrorRedirectUrl('');
            }
        } catch (error) {
            if (name === 'displayName') setErrorMessageDisplayName(error.message);
            if (name === 'issuer') setErrorMessageIssuer(error.message);
            if (name === 'publicKey') setErrorMessagePublicKey(error.message);
            if (name === 'jwksUri') setErrorMessageJwksUri(error.message);
            if (name === 'errorRedirectUrl') setErrorMessageErrorRedirectUrl(error.message);
        }
    };

    // 불러온 값이 서버 규칙에 맞지 않으면(이전에 저장된 값 등) 입력 전에도 이유를 보여 준다
    useEffect(() => {
        const url = formData.errorRedirectUrl.trim();
        if (url && !safeExternalUrl(url))
            setErrorMessageErrorRedirectUrl(t('adminLogin.jwt.errorRedirectUrlInvalid'));
    }, [formData.errorRedirectUrl, t]);

    useEffect(() => {
        const commonValid = errorMessageDisplayName === '' && formData.displayName.trim() !== '';

        const jwtKeyValid =
            formData.keySourceType === 'public_key'
                ? errorMessagePublicKey === '' && formData.publicKey.trim() !== ''
                : errorMessageJwksUri === '' && formData.jwksUri.trim() !== '';

        const jwtValid =
            isJwt() &&
            errorMessageIssuer === '' &&
            formData.issuer.trim() !== '' &&
            jwtKeyValid &&
            errorMessageErrorRedirectUrl === '' &&
            safeExternalUrl(formData.errorRedirectUrl.trim()) !== '';

        if (isJwt()) {
            setIsDisabled(!(commonValid && jwtValid));
        } else if (isOidc()) {
            setIsDisabled(oidcProviders.length === 0);
        } else {
            setIsDisabled(false);
        }
    }, [
        loginType,
        formData,
        oidcProviders,
        errorMessageDisplayName,
        errorMessageIssuer,
        errorMessagePublicKey,
        errorMessageJwksUri,
        errorMessageErrorRedirectUrl,
    ]);

    useEffect(() => {
        getLoginSettingInfo();
    }, []);

    const isDirty =
        initialSettings !== null &&
        (scope !== initialSettings.scope ||
            (scope === 'global' &&
                (loginType !== initialSettings.loginType ||
                    (isJwt() &&
                        JSON.stringify(formData) !== JSON.stringify(initialSettings.formData)) ||
                    (isOidc() &&
                        JSON.stringify(oidcProviders) !==
                            JSON.stringify(initialSettings.oidcProviders)))));

    return (
        <Box
            sx={{
                width: { xs: '100%', md: '100%' },
                maxWidth: { xs: 472, md: 840 },
                display: 'flex',
                flexDirection: 'column',
                alignItems: 'flex-end',
                alignSelf: { xs: 'flex-start', md: 'auto' },
                gap: '56px',
            }}
        >
            {/* 헤더 */}
            <Box
                sx={{ alignSelf: 'stretch', display: 'flex', flexDirection: 'column', gap: '8px' }}
            >
                <Typography sx={{ typography: 'h2', color: palette.text_100 }}>
                    {t('superAdmin.featureSetting.loginTitle')}
                </Typography>
                <Typography sx={{ typography: 'body6', color: palette.text_80 }}>
                    {t('superAdmin.featureSetting.infoBox')}
                </Typography>
            </Box>

            {/* 본문 */}
            <Box
                sx={{
                    alignSelf: 'stretch',
                    display: 'flex',
                    flexDirection: 'column',
                    alignItems: 'flex-end',
                    gap: '32px',
                }}
            >
                <Box
                    sx={{
                        alignSelf: 'stretch',
                        display: 'flex',
                        flexDirection: 'column',
                        gap: '24px',
                    }}
                >
                    {/* 적용 범위 */}
                    <Box
                        sx={{
                            alignSelf: 'stretch',
                            borderRadius: '6px',
                            display: 'inline-flex',
                            alignItems: 'center',
                            gap: '24px',
                        }}
                    >
                        <Box
                            sx={{
                                flex: '1 1 0',
                                display: 'inline-flex',
                                flexDirection: 'column',
                                gap: '4px',
                            }}
                        >
                            <Typography sx={{ typography: 'body4', color: palette.text_80 }}>
                                {t('superAdmin.featureSetting.scope.title')}
                            </Typography>
                            <Typography sx={{ typography: 'body9', color: palette.text_60 }}>
                                {t('superAdmin.featureSetting.scope.loginDesc')}
                            </Typography>
                        </Box>

                        <FormControl>
                            <RadioGroup
                                row
                                value={scope}
                                onChange={handleScopeChange}
                                sx={{ gap: '20px' }}
                            >
                                <FormControlLabel
                                    value="global"
                                    control={<StyledRadioButton value="global" sx={radioSx} />}
                                    label={
                                        <Typography
                                            sx={{ typography: 'body5', color: palette.text_80 }}
                                        >
                                            {t('superAdmin.featureSetting.scope.global')}
                                        </Typography>
                                    }
                                    sx={{ m: 0 }}
                                />
                                <FormControlLabel
                                    value="tenant"
                                    control={<StyledRadioButton value="tenant" sx={radioSx} />}
                                    label={
                                        <Typography
                                            sx={{ typography: 'body5', color: palette.text_80 }}
                                        >
                                            {t('superAdmin.featureSetting.scope.individual')}
                                        </Typography>
                                    }
                                    sx={{ m: 0 }}
                                />
                            </RadioGroup>
                        </FormControl>
                    </Box>

                    {scope === 'global' && <Divider sx={{ borderColor: palette.divider_8 }} />}

                    {/* 로그인 방식 */}
                    {scope === 'global' && (
                        <Box
                            sx={{
                                alignSelf: 'stretch',
                                display: 'flex',
                                flexDirection: 'column',
                                gap: '14px',
                            }}
                        >
                            <Typography sx={{ typography: 'body4', color: palette.text_80 }}>
                                {t('adminLogin.field')}
                            </Typography>

                            <FormControl sx={{ width: '100%' }}>
                                <RadioGroup
                                    name="loginAuth"
                                    value={loginType}
                                    onChange={handleLoginTypeChange}
                                    sx={{ display: 'flex', flexDirection: 'column', gap: '4px' }}
                                >
                                    {[
                                        {
                                            value: 'local',
                                            label: t('adminLogin.localAuth'),
                                            desc: t('adminLogin.localFieldDesc'),
                                        },
                                        {
                                            value: 'oidc',
                                            label: t('admin.loginSetting.loginMethod.oidc'),
                                            desc: t('admin.loginSetting.oidcInfoBox.desc'),
                                        },
                                        {
                                            value: 'jwt',
                                            label: t('adminLogin.jwtAuth'),
                                            desc: t('adminLogin.jwtFieldDesc'),
                                        },
                                    ].map(({ value, label, desc }) => (
                                        <FormControlLabel
                                            key={value}
                                            value={value}
                                            control={<StyledRadioButton value={value} />}
                                            sx={{
                                                m: 0,
                                                p: '8px',
                                                borderRadius: '40px',
                                                gap: '8px',
                                                alignItems: 'flex-start',
                                            }}
                                            label={
                                                <Stack direction="column" gap="8px">
                                                    <Stack
                                                        direction="row"
                                                        alignItems="center"
                                                        gap="6px"
                                                        sx={{ mt: '1px' }}
                                                    >
                                                        <Typography variant="body5" color="text_80">
                                                            {label}
                                                        </Typography>
                                                        {savedLoginType === value && (
                                                            <Box
                                                                sx={{
                                                                    px: '8px',
                                                                    py: '2px',
                                                                    background: `${palette.text_tab_selected}26`,
                                                                    borderRadius: '25px',
                                                                    display: 'flex',
                                                                    justifyContent: 'center',
                                                                    alignItems: 'center',
                                                                }}
                                                            >
                                                                <Typography
                                                                    sx={{
                                                                        color: palette.text_tab_selected,
                                                                        typography:
                                                                            'caption_medium',
                                                                    }}
                                                                >
                                                                    {t('adminLogin.using')}
                                                                </Typography>
                                                            </Box>
                                                        )}
                                                    </Stack>
                                                    <Typography
                                                        sx={{
                                                            color: palette.text_80,
                                                            fontSize: '14px',
                                                            fontWeight: 400,
                                                            lineHeight: '20px',
                                                            whiteSpace: 'pre-line',
                                                            pb: '8px',
                                                        }}
                                                    >
                                                        {desc}
                                                    </Typography>
                                                </Stack>
                                            }
                                        />
                                    ))}
                                </RadioGroup>
                            </FormControl>

                            {isJwt() && (
                                <SuperAdminJwtSettings
                                    formData={formData}
                                    handleChange={handleChange}
                                    errorMessageDisplayName={errorMessageDisplayName}
                                    errorMessageIssuer={errorMessageIssuer}
                                    errorMessagePublicKey={errorMessagePublicKey}
                                    errorMessageJwksUri={errorMessageJwksUri}
                                    errorMessageErrorRedirectUrl={errorMessageErrorRedirectUrl}
                                />
                            )}
                            {isOidc() && (
                                <SuperAdminOidcSettings
                                    oidcProviders={oidcProviders}
                                    setOidcProviders={setOidcProviders}
                                />
                            )}
                        </Box>
                    )}
                </Box>

                {/* 버튼 */}
                <Stack
                    direction={{ xs: 'row', md: 'row-reverse' }}
                    justifyContent="flex-start"
                    alignItems="center"
                    gap="4px"
                    sx={{ alignSelf: 'stretch' }}
                >
                    <StyledButton
                        onClick={handleSave}
                        disabled={isDisabled || !isDirty}
                        sx={{
                            width: { xs: '80px', md: 'auto' },
                            height: { xs: '32px', md: '24px' },
                            px: { xs: '16px', md: '8px' },
                            py: '8px',
                            background: palette.btn_point_bg,
                            borderRadius: '4px',
                            minWidth: 'auto',
                            overflow: 'hidden',
                            gap: '7px',
                            '&:hover': { background: palette.btn_point_bg },
                        }}
                    >
                        <Typography
                            sx={{
                                fontSize: '12px',
                                color: palette.white,
                                lineHeight: '16px',
                                fontWeight: 400,
                            }}
                        >
                            {t('common.button.save')}
                        </Typography>
                    </StyledButton>
                </Stack>
            </Box>
        </Box>
    );
}
