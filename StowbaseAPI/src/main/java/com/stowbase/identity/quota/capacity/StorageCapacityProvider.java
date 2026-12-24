package com.stowbase.identity.quota.capacity;

/** 스토리지에 남은 용량 — 스토리지를 가진 모듈이 구현한다 */
public interface StorageCapacityProvider {

    StorageCapacity getStorageCapacity();
}
