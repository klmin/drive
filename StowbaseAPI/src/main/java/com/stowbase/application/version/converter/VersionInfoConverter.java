package com.stowbase.application.version.converter;

import com.stowbase.application.version.info.VersionListInfo;
import com.stowbase.resource.version.data.ResourceVersionData;
import java.util.List;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface VersionInfoConverter {

    VersionListInfo toListInfo(ResourceVersionData data);

    List<VersionListInfo> toListInfos(List<ResourceVersionData> data);
}
