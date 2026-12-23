package com.stowbase.application.recent.converter;

import com.stowbase.application.recent.info.RecentListInfo;
import com.stowbase.recent.data.RecentResourceShareData;
import org.mapstruct.Mapper;

import java.util.List;

@Mapper(componentModel = "spring")
public interface RecentInfoConverter {

    RecentListInfo toListInfo(RecentResourceShareData data);

    List<RecentListInfo> toListInfos(List<RecentResourceShareData> data);

}
