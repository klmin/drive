package com.stowbase.drive.storage.properties;

import com.stowbase.drive.storage.enums.StorageType;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("storage")
public record StorageProperty(StorageType type) {}
