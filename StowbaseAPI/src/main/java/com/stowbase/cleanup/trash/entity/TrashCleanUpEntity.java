package com.stowbase.cleanup.trash.entity;

import com.stowbase.partition.UserResourceGroup;
import com.stowbase.postprocess.orchestrator.dto.PostProcessTrashDto;

import java.util.List;
import java.util.Map;

public record TrashCleanUpEntity(
        Map<Integer, Long> userTotalSizeMap,
        List<PostProcessTrashDto> postProcessTrashDtoList,
        List<UserResourceGroup> userResourceGroupList,
        List<String> deleteKeyList
) {
}
