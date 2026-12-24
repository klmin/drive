package com.stowbase.drive.resource.version.converter;

import com.stowbase.drive.resource.entity.Resource;
import com.stowbase.drive.resource.version.dto.ResourceVersionSaveDto;
import com.stowbase.drive.resource.version.entity.ResourceVersion;
import com.stowbase.drive.resource.version.enums.ResourceVersionStatus;
import com.stowbase.drive.resource.version.query.ResourceVersionDeleteQuery;
import com.stowbase.drive.resource.version.query.ResourceVersionDeleteSeqListQuery;
import com.stowbase.drive.resource.version.query.ResourceVersionFindQuery;
import com.stowbase.drive.resource.version.query.ResourceVersionListQuery;
import com.stowbase.drive.resource.version.query.ResourceVersionNumberQuery;
import com.stowbase.drive.resource.version.query.ResourceVersionUserUpdateQuery;
import com.stowbase.drive.resource.version.query.ResourcesVersionUserUpdateQuery;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring", imports = ResourceVersionStatus.class)
public interface ResourceVersionConverter {

    ResourceVersionSaveDto toResourceVersionSaveDto(
            Integer userSeq,
            Long resourceSeq,
            Integer ownerSeq,
            String resourceSaveName,
            Integer versionNumber,
            Long sizeByte,
            Instant versionRegisterDate,
            Integer registerUserSeq);

    ResourceVersion toSaveResourceVersion(ResourceVersionSaveDto dto, ResourceVersionStatus status);

    ResourceVersionDeleteQuery toDeleteResourceVersionQuery(Long resourceVersionSeq, Long resourceSeq, int userSeq);

    @Mapping(target = "tempOffset", constant = "100000")
    ResourceVersionNumberQuery toResourceVersionDecreaseNumberQuery(
            Long resourceSeq, int userSeq, ResourceVersionStatus status, Integer versionNumber);

    @Mapping(target = "status", expression = "java(ResourceVersionStatus.SUCCESS)")
    ResourceVersionFindQuery toResourceVersionFindQuery(Long resourceVersionSeq, Long resourceSeq, int userSeq);

    ResourceVersionListQuery toResourceVersionListQuery(Long resourceSeq, int userSeq, List<Long> resourceSeqList);

    ResourceVersionDeleteSeqListQuery toResourceVersionDeleteSeqListQuery(List<Long> resourceSeqList, int userSeq);

    ResourceVersionUserUpdateQuery toResourceVersionUserUpdateQuery(Long resourceSeq, int userSeq, int changeUserSeq);

    ResourcesVersionUserUpdateQuery toResourcesVersionUserUpdateQuery(
            Collection<Long> resourceSeqList, int userSeq, int changeUserSeq);

    Resource toOverwriteResource(Long resourceSeq, int userSeq, long sizeByte);
}
