package com.stowbase.identity.sso.provider.converter;

import com.stowbase.identity.sso.protocol.data.SsoProtocolData;
import com.stowbase.identity.sso.protocol.query.SsoProtocolBySeqListQuery;
import com.stowbase.identity.sso.provider.data.SsoProviderData;
import com.stowbase.identity.sso.provider.data.SsoProviderDetailData;
import com.stowbase.identity.sso.provider.dto.SsoProviderUpsertDto;
import com.stowbase.identity.sso.provider.entity.SsoProvider;
import com.stowbase.identity.sso.provider.enums.SsoProviderProtocolType;
import com.stowbase.identity.sso.provider.enums.SsoProviderScope;
import com.stowbase.identity.sso.provider.enums.SsoProviderStatus;
import com.stowbase.identity.sso.provider.query.SsoProviderActiveCheckQuery;
import com.stowbase.identity.sso.provider.query.SsoProviderByProtocolQuery;
import com.stowbase.identity.sso.provider.query.SsoProviderDisplayNameCheckQuery;
import com.stowbase.identity.sso.provider.query.SsoProviderFindQuery;
import com.stowbase.identity.sso.provider.query.SsoProviderGlobalActiveCheckQuery;
import com.stowbase.identity.sso.provider.query.SsoProviderGlobalByProtocolQuery;
import com.stowbase.identity.sso.provider.query.SsoProviderGlobalListQuery;
import com.stowbase.identity.sso.provider.query.SsoProviderListQuery;
import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(
        componentModel = "spring",
        imports = {SsoProviderStatus.class})
public interface SsoProviderConverter {

    @Mapping(target = "sortOrder", expression = "java(dto.getSortOrder() == null ? 0 : dto.getSortOrder())")
    SsoProvider toUpsertSsoProvider(SsoProviderUpsertDto dto);

    SsoProviderFindQuery toSsoProviderFindQuery(Integer ssoProviderSeq);

    SsoProviderDetailData toSsoProviderDetailData(SsoProviderData ssoProviderData, SsoProtocolData ssoProtocolData);

    SsoProviderActiveCheckQuery toSsoProviderActiveCheckQuery(Integer tenantSeq, SsoProviderProtocolType protocolType);

    SsoProviderGlobalActiveCheckQuery toSsoProviderGlobalActiveCheckQuery(SsoProviderProtocolType protocolType);

    SsoProviderDisplayNameCheckQuery toSsoProviderDisplayNameCheckQuery(
            SsoProviderScope scope, Integer tenantSeq, String displayName, Integer excludeSsoProviderSeq);

    SsoProviderListQuery toSsoProviderListQuery(Integer tenantSeq, SsoProviderProtocolType protocolType);

    SsoProviderGlobalListQuery toSsoProviderGlobalListQuery(SsoProviderProtocolType protocolType);

    default SsoProtocolBySeqListQuery toSsoProtocolBySeqListQuery(List<Integer> ssoProviderSeqList) {
        return SsoProtocolBySeqListQuery.builder()
                .ssoProviderSeqList(ssoProviderSeqList)
                .build();
    }

    SsoProviderByProtocolQuery toSsoProviderByProtocolQuery(
            Integer tenantSeq, SsoProviderProtocolType protocolType, SsoProviderStatus status);

    SsoProviderGlobalByProtocolQuery toSsoProviderGlobalByProtocolQuery(
            SsoProviderProtocolType protocolType, SsoProviderStatus status);
}
