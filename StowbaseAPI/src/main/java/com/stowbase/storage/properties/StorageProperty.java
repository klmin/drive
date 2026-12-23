package com.stowbase.storage.properties;

import com.stowbase.storage.enums.StorageType;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("storage")
public record StorageProperty
(
    StorageType type
)
{
}
