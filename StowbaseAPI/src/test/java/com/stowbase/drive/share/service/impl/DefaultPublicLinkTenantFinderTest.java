package com.stowbase.drive.share.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;

import com.stowbase.drive.resource.data.ResourceTokenAccessData;
import com.stowbase.drive.resource.service.ResourceFindService;
import com.stowbase.drive.share.data.SharedResourceNearestData;
import com.stowbase.drive.share.enums.ShareType;
import com.stowbase.drive.share.service.ShareFindService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
@DisplayName("DefaultPublicLinkTenantFinder — 공개 링크 공유일 때만 테넌트를 알려 준다")
class DefaultPublicLinkTenantFinderTest {

    private static final String TOKEN = "link-token";
    private static final int TENANT = 7;

    @Mock
    private ResourceFindService resourceFindService;

    @Mock
    private ShareFindService shareFindService;

    @InjectMocks
    private DefaultPublicLinkTenantFinder finder;

    @Test
    @DisplayName("공개 링크면 파일의 테넌트")
    void publicLink() {
        givenResource();
        givenShare(ShareType.PUBLIC_LINK);

        assertThat(finder.findTenantSeq(TOKEN)).contains(TENANT);
    }

    @ParameterizedTest
    @EnumSource(value = ShareType.class, names = "PUBLIC_LINK", mode = EnumSource.Mode.EXCLUDE)
    @DisplayName("공개 링크가 아닌 공유면 비어 있다")
    void otherShareType(ShareType shareType) {
        givenResource();
        givenShare(shareType);

        assertThat(finder.findTenantSeq(TOKEN)).isEmpty();
    }

    @Test
    @DisplayName("공유가 풀렸으면 비어 있다")
    void noShare() {
        givenResource();

        assertThat(finder.findTenantSeq(TOKEN)).isEmpty();
    }

    @Test
    @DisplayName("토큰에 맞는 파일이 없으면 공유를 보지 않고 비어 있다")
    void unknownToken() {
        assertThat(finder.findTenantSeq(TOKEN)).isEmpty();

        verifyNoInteractions(shareFindService);
    }

    private void givenResource() {
        given(resourceFindService.findResourceByShareToken(TOKEN, false))
                .willReturn(ResourceTokenAccessData.builder()
                        .resourceSeq(10L)
                        .userSeq(20)
                        .tenantSeq(TENANT)
                        .build());
    }

    private void givenShare(ShareType shareType) {
        given(shareFindService.findNearestSelfOrShareByResource(10L, 20, false))
                .willReturn(
                        SharedResourceNearestData.builder().shareType(shareType).build());
    }
}
