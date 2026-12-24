package com.stowbase.identity.user.event;

import java.util.List;

/** 영구 삭제된 사용자들의 프로필 이미지 — 스토리지 객체는 드라이브가 커밋 뒤 지운다 */
public record ProfileImagesDeletedEvent(List<String> storageKeys) {}
