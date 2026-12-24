package com.stowbase.identity.auth.token.blacklist.query;

import java.time.Instant;

public record BlacklistTokenExpireQuery(Instant expirationThreshold) {}
