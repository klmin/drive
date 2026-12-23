package com.stowbase.application.resource.converter;

import com.stowbase.resource.data.ResourceHierarchyData;
import com.stowbase.resource.util.zip.DownloadZipEntry;
import java.util.List;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface ResourceToZipEntryConverter {

    List<DownloadZipEntry> toDownloadZipEntries(List<ResourceHierarchyData> list);
}
