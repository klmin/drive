package com.thinkfree.drive.api.v1.assistant;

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
 * AI 어시스턴트 API — 기본 테스트 컨텍스트는 문서 AI 가 꺼져 있어(빈 없음) 503. 대화 흐름은 DocumentAiPipelineIntegrationTest 가 본다.
 */
@WithMockUserCustom(userSeq = DriveFixtures.ADMIN, roles = "ROLE_USER")
class AssistantConversationControllerTest extends AbstractMvcTest {

    @BeforeAll
    static void setUp() {
        initBaseUrl("/api/v1/assistant/conversations");
    }

    @Test
    void 서버에서_꺼져_있으면_503() throws Exception {
        mockMvcPerform(withHost(MockMvcRequestBuilders.post("/api/v1/assistant/conversations")
                                                      .contentType(MediaType.APPLICATION_JSON)
                                                      .content("{\"question\":\"영업 목표?\",\"scope\":[{\"ss\":1,\"resourceSeq\":10}]}")))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message").value("서버에 AI 서비스가 설정되어 있지 않습니다."));
        mockMvcPerform(withHost(MockMvcRequestBuilders.get("/api/v1/assistant/conversations")))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void 범위_항목이_비면_400() throws Exception {
        mockMvcPerform(withHost(MockMvcRequestBuilders.post("/api/v1/assistant/conversations")
                                                      .contentType(MediaType.APPLICATION_JSON)
                                                      .content("{\"question\":\"영업 목표?\",\"scope\":[{\"ss\":1}]}")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void 칩_재검색_조건을_받는다_모르는_형식은_400() throws Exception {
        mockMvcPerform(withHost(MockMvcRequestBuilders.post("/api/v1/assistant/conversations/1/turns")
                                                      .contentType(MediaType.APPLICATION_JSON)
                                                      .content("{\"criteria\":{\"keyword\":\"견적서\",\"fileType\":\"PDF\",\"ownerIds\":[\"a@b.com\"],"
                                                               + "\"from\":\"2026-11-01\",\"to\":\"2026-11-30\",\"sortBy\":\"UPDATE\",\"sortOrder\":\"DESC\"}}")))
                .andExpect(status().isServiceUnavailable());
        mockMvcPerform(withHost(MockMvcRequestBuilders.post("/api/v1/assistant/conversations/1/turns")
                                                      .contentType(MediaType.APPLICATION_JSON)
                                                      .content("{\"criteria\":{\"fileType\":\"VIDEO\"}}")))
                .andExpect(status().isBadRequest());
    }
}
