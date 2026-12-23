package com.stowbase.common.util;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import tools.jackson.core.JacksonException;
import tools.jackson.dataformat.xml.XmlMapper;
import tools.jackson.dataformat.xml.XmlWriteFeature;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public class XmlUtil {

    private static final XmlMapper xmlMapper =
            XmlMapper.builder().enable(XmlWriteFeature.WRITE_XML_DECLARATION).build();

    public static String writeValueAsString(Object obj) {
        try {
            return xmlMapper.writeValueAsString(obj);
        } catch (JacksonException e) {
            throw new RuntimeException("Failed to convert object to XML", e);
        }
    }

    public static <T> T readValue(String value, Class<T> valueType) {
        try {
            return xmlMapper.readValue(value, valueType);
        } catch (JacksonException e) {
            throw new RuntimeException("Failed to read object to XML", e);
        }
    }
}
