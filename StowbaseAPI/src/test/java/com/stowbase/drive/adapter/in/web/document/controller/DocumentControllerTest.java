package com.stowbase.drive.adapter.in.web.document.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stowbase.abstracts.AbstractMvcTest;
import com.stowbase.common.response.ApiResponse;
import com.stowbase.drive.document.enums.DocumentTemplateType;
import com.stowbase.identity.security.WithMockUserCustom;
import java.util.HashMap;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;

@Slf4j
@WithMockUserCustom
@Transactional
class DocumentControllerTest extends AbstractMvcTest {

    @BeforeAll
    static void setUp() {
        initBaseUrl("/api/v1/documents");
    }

    @Test
    @WithMockUserCustom(userSeq = 1)
    // @Transactional
    @Disabled("dev DB 고정 데이터 의존(AUTH_009) — StowbaseFixtures 로 옮길 때 다시 켠다")
    void create() throws InterruptedException {

        Integer ss = null;
        Long pfs = null;
        DocumentTemplateType documentTemplateType = DocumentTemplateType.NOTE;
        String tt = documentTemplateType.toString().toLowerCase();

        Map<String, Object> param = new HashMap<>();
        param.put("ss", ss);
        param.put("pfs", pfs);
        param.put("tt", tt);

        ApiResponse<Void> response = postForObject(param, new TypeReference<>() {}, status().isCreated());
        assertEquals(CREATED.value(), response.getCode());
        assertEquals(CREATED.getReasonPhrase(), response.getMessage());
        Thread.sleep(2000);
        //        postForObject(param, new TypeReference<>() {}, status().isCreated());
        //
        //        postForObject(param, new TypeReference<>() {}, status().isCreated());

    }
}
