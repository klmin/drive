package com.stowbase.content.adapter.in.web.config.usecase;

import com.stowbase.common.security.TenantContext;
import com.stowbase.content.adapter.in.web.config.converter.ClientConfigResponseConverter;
import com.stowbase.content.adapter.in.web.config.response.ClientConfigResponse;
import com.stowbase.content.docai.config.DocumentAiProperty;
import com.stowbase.drive.share.setting.facade.ShareSettingFacade;
import com.stowbase.identity.tenant.service.TenantFindService;
import com.stowbase.platform.systemconfig.service.SystemConfigFindService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 화면이 처음 읽는 설정 — 공유·문서 AI 까지 한 번에 담으므로 아래 모듈을 모두 아는 content 에 둔다 */
@Service
@RequiredArgsConstructor
public class ClientConfigUseCase {

    private final SystemConfigFindService systemConfigFindService;
    private final TenantFindService tenantFindService;
    private final ShareSettingFacade shareSettingFacade;
    private final DocumentAiProperty documentAiProperty;
    private final ClientConfigResponseConverter clientConfigResponseConverter;

    public ClientConfigResponse getClientConfig() {
        int tenantSeq = TenantContext.getOrThrow();
        // 슈퍼어드민 전체적용 중이면 글로벌 shareStatus, 아니면 테넌트 shareStatus 반환
        boolean shareStatus = shareSettingFacade.resolve(tenantSeq).shareEnabled();
        var dto = systemConfigFindService.findClientConfig(tenantSeq, shareStatus);
        int tenantCount = tenantFindService.countActiveSelfManagedTenants();
        boolean documentAiStatus =
                documentAiProperty.embedding().isConfigured() && systemConfigFindService.isDocumentAiEnabled(tenantSeq);
        boolean assistantSearchStatus =
                documentAiStatus && documentAiProperty.assistant().search().enabled();
        return clientConfigResponseConverter.toResponse(dto, tenantCount, documentAiStatus, assistantSearchStatus);
    }
}
