package com.stowbase.identity.sso.protocol.jwt.service;

import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.identity.sso.protocol.dto.SsoProtocolUpsertDto;
import com.stowbase.identity.sso.protocol.jwt.converter.JwtConfigConverter;
import com.stowbase.identity.sso.protocol.jwt.data.SsoJwtConfigData;
import com.stowbase.identity.sso.protocol.jwt.dto.SsoJwtConfigDto;
import com.stowbase.identity.sso.protocol.jwt.exception.SsoProtocolJwtErrorCode;
import com.stowbase.identity.sso.protocol.jwt.repository.SsoJwtConfigRepository;
import com.stowbase.identity.sso.protocol.service.SsoProtocolService;
import com.stowbase.identity.sso.provider.enums.SsoProviderProtocolType;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional
public class SsoJwtConfigService implements SsoProtocolService {

    private final JwtConfigConverter jwtConfigConverter;
    private final SsoJwtConfigRepository ssoJwtConfigRepository;
    private final SsoJwtConfigFindService ssoJwtConfigFindService;

    @Override
    public SsoProviderProtocolType supports() {
        return SsoProviderProtocolType.JWT;
    }

    @Override
    public void upsert(int ssoProviderSeq, SsoProtocolUpsertDto dto) {
        var upsertDto = (SsoJwtConfigDto.Upsert) dto;
        validateIssuerUniqueness(upsertDto.getIssuer(), ssoProviderSeq);
        var entity = jwtConfigConverter.toUpsertJwtConfig(upsertDto, ssoProviderSeq);
        ssoJwtConfigRepository.upsert(entity);
    }

    @Override
    public void deleteByProviders(List<Integer> ssoProviderSeqList) {
        ssoJwtConfigRepository.deleteByProviders(ssoProviderSeqList);
    }

    private void validateIssuerUniqueness(String issuer, int ssoProviderSeq) {
        SsoJwtConfigData existing = ssoJwtConfigFindService.findByIssuer(issuer);
        if (existing != null && existing.getSsoProviderSeq() != ssoProviderSeq) {
            throw ApiRuntimeException.type(SsoProtocolJwtErrorCode.DUPLICATE_ISSUER);
        }
    }
}
