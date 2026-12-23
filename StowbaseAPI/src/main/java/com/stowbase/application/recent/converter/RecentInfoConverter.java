package com.stowbase.application.recent.converter;

import com.stowbase.application.recent.info.RecentListInfo;
import com.stowbase.recent.data.RecentResourceShareData;
import java.util.List;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface RecentInfoConverter {

    RecentListInfo toListInfo(RecentResourceShareData data);

    List<RecentListInfo> toListInfos(List<RecentResourceShareData> data);
}
