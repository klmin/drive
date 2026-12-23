package com.thinkfree.drive.api.v1.documentai;

import com.thinkfree.drive.abstracts.AbstractMvcTest;
import com.thinkfree.drive.common.DriveFixtures;
import com.thinkfree.drive.config.security.WithMockUserCustom;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 질의응답 API — 기본 테스트 컨텍스트는 문서 AI 가 꺼져 있어(빈 없음) 503. 검색·권한 필터·답변은 DocumentAiPipelineIntegrationTest 가 본다.
 */
@WithMockUserCustom(userSeq = DriveFixtures.ADMIN, roles = "ROLE_USER")
class DocumentQuestionControllerTest extends AbstractMvcTest {

    @BeforeAll
    static void setUp() {
        initBaseUrl("/api/v1/document-ai/questions");
    }

    @Test
    void 서버에서_꺼져_있으면_503() throws Exception {
        mockMvcPerform(withHost(MockMvcRequestBuilders.post("/api/v1/document-ai/questions")
                                                      .contentType(MediaType.APPLICATION_JSON)
                                                      .content("{\"question\":\"3분기 매출은?\"}")))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message").value("서버에 AI 서비스가 설정되어 있지 않습니다."));
    }
}
