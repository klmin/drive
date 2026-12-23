package com.stowbase.application.version.converter;

import com.stowbase.application.version.info.VersionListInfo;
import com.stowbase.resource.version.data.ResourceVersionData;
import org.mapstruct.Mapper;

import java.util.List;

@Mapper(componentModel = "spring")
public interface VersionInfoConverter {

    VersionListInfo toListInfo(ResourceVersionData data);

    List<VersionListInfo> toListInfos(List<ResourceVersionData> data);

}
