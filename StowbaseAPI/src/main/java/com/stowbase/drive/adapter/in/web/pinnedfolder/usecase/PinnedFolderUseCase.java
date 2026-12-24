package com.stowbase.drive.adapter.in.web.pinnedfolder.usecase;

import com.stowbase.common.util.MapStructUtil;
import com.stowbase.drive.adapter.in.web.pinnedfolder.converter.PinnedFolderRequestConverter;
import com.stowbase.drive.adapter.in.web.pinnedfolder.converter.PinnedFolderResponseConverter;
import com.stowbase.drive.adapter.in.web.pinnedfolder.request.PinnedFolderSaveRequest;
import com.stowbase.drive.adapter.in.web.pinnedfolder.response.PinnedFolderListResponse;
import com.stowbase.drive.pinnedfolder.service.PinnedFolderFindService;
import com.stowbase.drive.pinnedfolder.service.PinnedFolderService;
import com.stowbase.drive.resource.converter.ResourceConverter;
import com.stowbase.drive.resource.enums.ResourceType;
import com.stowbase.drive.resource.service.ResourceFindService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class PinnedFolderUseCase {

    private final PinnedFolderRequestConverter pinnedFolderRequestConverter;
    private final PinnedFolderResponseConverter pinnedFolderResponseConverter;
    private final ResourceConverter resourceConverter;
    private final ResourceFindService resourceFindService;
    private final PinnedFolderService pinnedFolderService;
    private final PinnedFolderFindService pinnedFolderFindService;

    public List<PinnedFolderListResponse> listPinnedFolders(int userSeq) {
        var pinnedFolderListQuery = pinnedFolderRequestConverter.toPinnedFolderListQuery(userSeq);
        var list = pinnedFolderFindService.findPinnedFolders(pinnedFolderListQuery);
        return pinnedFolderResponseConverter.toPinnedFolderListResponse(list);
    }

    public void pinFolder(PinnedFolderSaveRequest request, int userSeq) {
        var sharedByUserSeq = MapStructUtil.resolveUserSeq(request.ss(), userSeq);
        var pinnedFolderSaveDto = pinnedFolderRequestConverter.toPinnedFolderSaveDto(request, userSeq, sharedByUserSeq);
        var resourceFindQuery = resourceConverter.toFindQuery(
                pinnedFolderSaveDto.getResourceSeq(), sharedByUserSeq, ResourceType.FOLDER, false);
        resourceFindService.findDetail(resourceFindQuery);
        pinnedFolderService.pinFolder(pinnedFolderSaveDto);
    }

    public void unpinFolder(Long pinnedFolderSeq, int userSeq) {
        var pinnedFolderDeleteQuery = pinnedFolderRequestConverter.toPinnedFolderDeleteQuery(userSeq, pinnedFolderSeq);
        pinnedFolderService.unpinFolder(pinnedFolderDeleteQuery);
    }
}
