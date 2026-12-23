package com.stowbase.application.resource.converter;

import com.stowbase.resource.data.ResourceHierarchyData;
import com.stowbase.util.zip.DownloadZipEntry;
import org.mapstruct.Mapper;

import java.util.List;

@Mapper(componentModel = "spring")
public interface ResourceToZipEntryConverter {

    List<DownloadZipEntry> toDownloadZipEntries(List<ResourceHierarchyData> list);

}
