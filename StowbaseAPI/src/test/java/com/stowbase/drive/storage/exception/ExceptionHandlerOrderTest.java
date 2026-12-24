package com.stowbase.drive.storage.exception;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stowbase.common.exception.ApiGlobalExceptionHandler;
import com.stowbase.drive.weboffice.exception.WebOfficeException;
import com.stowbase.drive.weboffice.exception.WebOfficeExceptionHandler;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

@DisplayName("업무 예외 처리기는 모든 예외를 받는 ApiGlobalExceptionHandler 보다 먼저 답한다")
@SpringJUnitWebConfig({
    ApiGlobalExceptionHandler.class, // 먼저 등록해도 @Order 로 뒤에 선다
    StorageExceptionHandler.class,
    WebOfficeExceptionHandler.class,
    ExceptionHandlerOrderTest.ThrowingController.class
})
class ExceptionHandlerOrderTest {

    @EnableWebMvc
    @RestController
    static class ThrowingController {

        @GetMapping("/storage")
        void storage() {
            throw StorageException.type(StorageErrorCode.NO_SUCH_KEY);
        }

        @GetMapping("/weboffice")
        void webOffice() {
            throw new WebOfficeException(HttpStatus.CONFLICT, "locked");
        }
    }

    @Autowired
    private WebApplicationContext context;

    @Test
    @DisplayName("StorageException 은 자기 오류 코드로 답한다")
    void storageException() throws Exception {
        MockMvcBuilders.webAppContextSetup(context)
                .build()
                .perform(get("/storage"))
                .andExpect(status().is(StorageErrorCode.NO_SUCH_KEY.getStatus().value()))
                .andExpect(jsonPath("$.errorCode").value(StorageErrorCode.NO_SUCH_KEY.getErrorCode()));
    }

    @Test
    @DisplayName("WebOfficeException 은 지정한 상태와 메시지로 답한다")
    void webOfficeException() throws Exception {
        MockMvcBuilders.webAppContextSetup(context)
                .build()
                .perform(get("/weboffice"))
                .andExpect(status().isConflict())
                .andExpect(content().string("locked"));
    }
}
