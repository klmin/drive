package com.stowbase.application.share.converter;

import com.stowbase.application.share.info.ShareDetailInfo;
import com.stowbase.application.share.info.ShareSaveInfo;
import com.stowbase.application.share.info.ShareUserInfo;
import com.stowbase.global.time.StowbaseTime;
import com.stowbase.share.data.ShareUserData;
import com.stowbase.share.data.ShareWithTargetsData;
import com.stowbase.share.result.ShareSaveResult;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.util.List;

@Mapper(componentModel = "spring", imports = StowbaseTime.class)
public interface ShareInfoConverter {

    // 공유 만료일은 달력 날짜 — 저장된 시각을 설정 시간대 날짜로
    @Mapping(target = "expireDate", expression = "java(StowbaseTime.toLocalDate(data.getExpireDate()))")
    ShareDetailInfo toDetailInfo(ShareWithTargetsData data, Boolean modifiable);

    ShareSaveInfo toSaveInfo(ShareSaveResult result);

    List<ShareUserInfo> toShareUserInfos(List<ShareUserData> data);

}
