package com.stowbase.drive.application.recent.converter;

import com.stowbase.drive.application.recent.info.RecentListInfo;
import com.stowbase.drive.recent.data.RecentResourceShareData;
import java.util.List;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface RecentInfoConverter {

    RecentListInfo toListInfo(RecentResourceShareData data);

    List<RecentListInfo> toListInfos(List<RecentResourceShareData> data);
}
