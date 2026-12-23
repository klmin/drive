package com.thinkfree.drive.global.exception;

import com.thinkfree.drive.pii.detect.PiiType;
import com.thinkfree.drive.pii.exception.PiiErrorCode;
import com.thinkfree.drive.pii.share.PiiShareFinding;
import com.thinkfree.drive.pii.share.PiiShareScope;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("ApiGlobalExceptionHandler — details 는 응답 errors 로, context 는 로그에만")
class ApiGlobalExceptionHandlerDetailsTest {

    @RestController
    static class FailingController {
        @GetMapping("/confirm")
        String confirm() {
            throw ApiRuntimeException.type(PiiErrorCode.SHARE_CONFIRM_REQUIRED)
                                     .with("internal", "로그에만")
                                     .details(new PiiShareFinding(PiiShareScope.PUBLIC_LINK, 2, Map.of(PiiType.RRN, 3), List.of("명단.xlsx", "급여.xlsx")));
        }

        @GetMapping("/plain")
        String plain() {
            throw ApiRuntimeException.type(PiiErrorCode.SHARE_BLOCKED).with("internal", "로그에만");
        }
    }

    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new FailingController())
                                                   .setControllerAdvice(new ApiGlobalExceptionHandler())
                                                   .build();

    @Test
    void details_가_있으면_errors_로_내려간다() throws Exception {
        mockMvc.perform(get("/confirm"))
               .andExpect(status().isConflict())
               .andExpect(jsonPath("$.errorCode").value("PII_001"))
               .andExpect(jsonPath("$.errors.scope").value("PUBLIC_LINK"))
               .andExpect(jsonPath("$.errors.highFiles").value(2))
               .andExpect(jsonPath("$.errors.counts.RRN").value(3))
               .andExpect(jsonPath("$.errors.files[1]").value("급여.xlsx"))
               .andExpect(jsonPath("$.errors.internal").doesNotExist());
    }

    @Test
    void details_가_없으면_errors_가_없다() throws Exception {
        mockMvc.perform(get("/plain"))
               .andExpect(status().isForbidden())
               .andExpect(jsonPath("$.errorCode").value("PII_002"))
               .andExpect(jsonPath("$.errors").doesNotExist());
    }
}
