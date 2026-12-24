package com.stowbase.platform.basedomain.converter;

import com.stowbase.platform.basedomain.entity.BaseDomain;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface BaseDomainConverter {

    BaseDomain toUpsertBaseDomain(String baseDomain, String scheme, Integer port, Integer baseDomainSeq);
}
