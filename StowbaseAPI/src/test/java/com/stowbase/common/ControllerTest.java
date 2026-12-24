package com.stowbase.common;

import com.stowbase.identity.adapter.in.web.token.controller.TokenReissueController;
import com.stowbase.identity.auth.token.refresh.service.impl.DefaultRefreshTokenService;
import com.stowbase.identity.auth.utils.JwtProvider;
import com.stowbase.identity.security.config.SecurityConfig;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

@ImportAutoConfiguration(SecurityConfig.class)
@WebMvcTest({TokenReissueController.class})
public abstract class ControllerTest {
    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected ObjectMapper objectMapper;

    @MockitoBean
    protected JwtProvider jwtProvider;

    @MockitoBean
    protected DefaultRefreshTokenService refreshTokenService;

    protected String convertObjectToJson(Object data) throws JacksonException {
        return objectMapper.writeValueAsString(data);
    }
}
