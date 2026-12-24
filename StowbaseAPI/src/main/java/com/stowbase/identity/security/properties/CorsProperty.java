package com.stowbase.identity.security.properties;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("cors")
public record CorsProperty(List<String> allowedOrigins) {}
