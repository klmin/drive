package com.thinkfree.drive.api.v1.admin.documentai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.thinkfree.drive.abstracts.AbstractMvcTest;
import com.thinkfree.drive.api.response.ApiResponse;
import com.thinkfree.drive.api.v1.admin.documentai.request.DocumentAiSettingRequest;
import com.thinkfree.drive.api.v1.admin.documentai.response.DocumentAiStatusResponse;
import com.thinkfree.drive.config.security.WithMockUserCustom;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;

/** 기본 테스트 컨텍스트는 문서 AI 가 꺼져 있다(drive.document.enabled=false) — 설정 저장은 되고 백필은 거부된다 */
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
        assertThat(before.available()).isFalse();
        assertThat(before.enabled()).isFalse();

        putForObject(
                null, new DocumentAiSettingRequest(true), new TypeReference<ApiResponse<Void>>() {}, status().isOk());

        assertThat(currentStatus().enabled()).isTrue();
    }

    @Test
    void 서버에서_꺼져_있으면_백필은_503() {
        ApiResponse<Void> response =
                postForObject("backfill", new TypeReference<>() {}, status().isServiceUnavailable());

        assertThat(response.getCode()).isEqualTo(503);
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
