package com.stowbase.platform.adapter.in.web.build.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stowbase.abstracts.AbstractMvcTest;
import com.stowbase.common.util.DateUtil;
import com.stowbase.identity.security.WithMockUserCustom;
import com.stowbase.platform.adapter.in.web.build.response.BuildResponse;
import java.time.LocalDateTime;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.info.BuildProperties;
import org.springframework.core.env.Environment;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;

@Slf4j
@WithMockUserCustom
@Transactional
class BuildControllerTest extends AbstractMvcTest {

    @Autowired
    private BuildProperties buildProperties;

    @Autowired
    private Environment environment;

    @BeforeAll
    static void setUp() {
        initBaseUrl("/api/v1/build");
    }

    @Test
    void info() {

        BuildResponse response = getForObject(null, null, new TypeReference<>() {}, status().isOk());

        String version = buildProperties.getVersion();
        String name = buildProperties.getName();
        String buildCurrentTime = buildProperties.get("currentTime");
        String finalName = buildProperties.get("finalName");
        String[] activeProfiles = environment.getActiveProfiles();
        String profile = activeProfiles.length == 0 ? null : String.join(",", activeProfiles);

        LocalDateTime buildTime = DateUtil.parse(buildCurrentTime, "yyyyMMddHHmm");

        assertEquals(version, response.version());
        assertEquals(name, response.applicationName());
        assertEquals(finalName, response.buildFileName());
        assertEquals(buildTime, response.buildTime());
        assertEquals(profile, response.profile());
    }
}
