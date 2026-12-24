package com.stowbase.drive.application.resource.converter;

import com.stowbase.drive.resource.data.ResourceHierarchyData;
import com.stowbase.drive.resource.util.zip.DownloadZipEntry;
import java.util.List;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface ResourceToZipEntryConverter {

    List<DownloadZipEntry> toDownloadZipEntries(List<ResourceHierarchyData> list);
}
