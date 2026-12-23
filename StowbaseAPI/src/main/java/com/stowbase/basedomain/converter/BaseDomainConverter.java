package com.stowbase.basedomain.converter;

import com.stowbase.basedomain.entity.BaseDomain;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface BaseDomainConverter {
    
    BaseDomain toUpsertBaseDomain(String baseDomain, String scheme, Integer port, Integer baseDomainSeq);
}
