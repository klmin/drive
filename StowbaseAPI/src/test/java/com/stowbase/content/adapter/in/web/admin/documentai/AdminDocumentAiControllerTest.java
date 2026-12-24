package com.stowbase.content.adapter.in.web.admin.documentai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stowbase.abstracts.AbstractMvcTest;
import com.stowbase.common.response.ApiResponse;
import com.stowbase.content.adapter.in.web.admin.documentai.request.DocumentAiSettingRequest;
import com.stowbase.content.adapter.in.web.admin.documentai.response.DocumentAiStatusResponse;
import com.stowbase.identity.security.WithMockUserCustom;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;

/** 기본 테스트 컨텍스트에는 LLM 이 없다(STOWBASE_DOCUMENT_AI_PROVIDER=none) — 설정·백필(본문 검색)은 되고 LLM 기능만 없다 */
@WithMockUserCustom
@Transactional
class AdminDocumentAiControllerTest extends AbstractMvcTest {

    @BeforeAll
    static void setUp() {
        initBaseUrl("/api/v1/admins/document-ai");
    }

    @Test
    void 테넌트_opt_in_은_기본_꺼짐이고_관리자가_켤_수_있다() {
        DocumentAiStatusResponse before = currentStatus();
        assertThat(before.llmAvailable()).isFalse();
        assertThat(before.enabled()).isFalse();

        putForObject(
                null, new DocumentAiSettingRequest(true), new TypeReference<ApiResponse<Void>>() {}, status().isOk());

        assertThat(currentStatus().enabled()).isTrue();
    }

    @Test
    void 백필은_테넌트가_켜져_있어야_한다() {
        ApiResponse<Void> response = postForObject("backfill", new TypeReference<>() {}, status().isForbidden());

        assertThat(response.getCode()).isEqualTo(403);
    }

    @Test
    void enabled_가_없으면_400() {
        putForObject(null, java.util.Map.of(), new TypeReference<ApiResponse<Void>>() {}, status().isBadRequest());
    }

    private DocumentAiStatusResponse currentStatus() {
        ApiResponse<DocumentAiStatusResponse> response =
                getForObject(null, null, new TypeReference<>() {}, status().isOk());
        return response.getData();
    }
}
