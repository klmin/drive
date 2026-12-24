package com.stowbase.drive.weboffice.httpstorage;

import java.time.Duration;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Only lifetimes are deployment-wide; Office credentials are tenant settings. */
@Getter
@Setter
@ConfigurationProperties("tfo.storage")
public class HttpStorageProperties {
    private Duration openTtl = Duration.ofSeconds(60);
    private Duration sessionTtl = Duration.ofHours(24);
}
