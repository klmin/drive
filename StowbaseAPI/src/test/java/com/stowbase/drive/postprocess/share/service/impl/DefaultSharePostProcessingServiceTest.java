package com.stowbase.drive.postprocess.share.service.impl;

import static org.junit.jupiter.api.Assertions.*;

import com.stowbase.common.StowbaseIntegrationTest;
import com.stowbase.drive.postprocess.share.service.SharePostProcessingService;
import com.stowbase.drive.postprocess.share.service.dto.UnshareLookupNotifyDto;
import com.stowbase.drive.resource.enums.ResourceType;
import com.stowbase.identity.security.WithMockUserCustom;
import java.time.Instant;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

@StowbaseIntegrationTest
@Slf4j
class DefaultSharePostProcessingServiceTest {

    @Autowired
    public SharePostProcessingService sharePostProcessingService;

    @WithMockUserCustom
    @Test
    @Transactional
    void processUnsharedByMoveAndNotify() {
        var unshareLookupNotifyDto = UnshareLookupNotifyDto.builder()
                .userSeq(1)
                .userName("test")
                .actorUserSeq(1)
                .targetUserSeq(1)
                .resourceType(ResourceType.FILE)
                .resourceSeqList(List.of(5281L))
                .fileName("testFile")
                .occurredDatetime(Instant.now())
                .build();
        sharePostProcessingService.processUnsharedByMoveAndNotify(unshareLookupNotifyDto);
    }
}
