package com.stowbase.common.objectmapper.util;

import com.stowbase.common.objectmapper.exception.JsonProcessingRuntimeException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.mapstruct.Named;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

@Component
@RequiredArgsConstructor
@Slf4j
public class ObjectMapperUtil {
    private final ObjectMapper objectMapper;

    @Named("writeValueAsString")
    public String writeValueAsString(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (JacksonException e) {
            log.error("[writeValueAsString Exception]", e);
            throw new JsonProcessingRuntimeException("Failed to convert object to JSON string", e);
        }
    }
}
