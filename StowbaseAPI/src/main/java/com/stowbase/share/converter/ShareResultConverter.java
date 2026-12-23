package com.stowbase.share.converter;

import com.stowbase.share.entity.Share;
import com.stowbase.share.result.ShareSaveResult;
import com.stowbase.share.target.result.ShareTargetSaveResult;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;


@Mapper(componentModel = "spring")
public interface ShareResultConverter {
    
    @Mapping(target="actorUserSeq", source = "share.registerUserSeq")
    @Mapping(target="occurredDatetime", expression = "java(share.getRegisterDate())")
    ShareSaveResult toShareSaveResult(Share share, ShareTargetSaveResult shareTargetSaveResult);
    
}
