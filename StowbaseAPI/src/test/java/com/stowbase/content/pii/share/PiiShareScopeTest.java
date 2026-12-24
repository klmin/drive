package com.stowbase.content.pii.share;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

import com.stowbase.drive.share.enums.ShareType;
import com.stowbase.identity.user.data.UserData;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

class PiiShareScopeTest {

    private static final int OWN = 1;
    private static final int OTHER = 2;

    @Test
    void 전체_공개로_새로_바뀔_때만_전체_공개_노출이다() {
        assertThat(PiiShareScope.of(null, ShareType.PUBLIC_LINK, List.of(), Set.of(), OWN))
                .isEqualTo(PiiShareScope.PUBLIC_LINK);
        assertThat(PiiShareScope.of(ShareType.ORG_LINK, ShareType.PUBLIC_LINK, List.of(), Set.of(), OWN))
                .isEqualTo(PiiShareScope.PUBLIC_LINK);
        assertThat(PiiShareScope.of(ShareType.PUBLIC_LINK, ShareType.PUBLIC_LINK, List.of(), Set.of(), OWN))
                .isNull(); // 권한만 바꾸는 수정
    }

    @Test
    void 다른_테넌트_사용자를_새로_넣을_때만_외부_노출이다() {
        var outsider = user(30, OTHER);

        assertThat(PiiShareScope.of(null, ShareType.SPECIFIC_USERS, List.of(user(20, OWN), outsider), Set.of(), OWN))
                .isEqualTo(PiiShareScope.EXTERNAL_USERS);
        assertThat(PiiShareScope.of(
                        ShareType.SPECIFIC_USERS, ShareType.SPECIFIC_USERS, List.of(outsider), Set.of(30), OWN))
                .isNull(); // 이미 공유받은 사람
        assertThat(PiiShareScope.of(ShareType.PUBLIC_LINK, ShareType.PUBLIC_LINK, List.of(outsider), Set.of(), OWN))
                .isEqualTo(PiiShareScope.EXTERNAL_USERS);
    }

    @Test
    void 회사_안으로의_공유는_노출이_아니다() {
        assertThat(PiiShareScope.of(null, ShareType.ORG_LINK, List.of(), Set.of(), OWN))
                .isNull();
        assertThat(PiiShareScope.of(ShareType.PUBLIC_LINK, ShareType.ORG_LINK, List.of(), Set.of(), OWN))
                .isNull(); // 좁히는 수정
        assertThat(PiiShareScope.of(null, ShareType.SPECIFIC_USERS, List.of(user(20, OWN)), Set.of(), OWN))
                .isNull();
    }

    private static UserData user(int userSeq, int tenantSeq) {
        UserData u = Mockito.mock(UserData.class);
        given(u.getUserSeq()).willReturn(userSeq);
        given(u.getTenantSeq()).willReturn(tenantSeq);
        return u;
    }
}
