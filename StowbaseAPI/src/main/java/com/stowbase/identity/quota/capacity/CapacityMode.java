package com.stowbase.identity.quota.capacity;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;

@AllArgsConstructor(access = AccessLevel.PRIVATE)
public enum CapacityMode {
    LIMITED,
    UNLIMITED
}
