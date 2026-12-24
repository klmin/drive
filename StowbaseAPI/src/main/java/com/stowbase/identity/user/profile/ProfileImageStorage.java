package com.stowbase.identity.user.profile;

import com.stowbase.common.file.model.FileData;
import com.stowbase.common.file.model.FileRange;
import org.springframework.web.multipart.MultipartFile;

/** 프로필 이미지 저장소 — 스토리지를 가진 모듈이 구현한다 */
public interface ProfileImageStorage {

    /** 실패하면 PROFILE_UPLOAD_FAIL */
    void upload(MultipartFile image, String key);

    /** 실패하면 PROFILE_DELETE_FAIL */
    void delete(String key);

    /** @param range 읽을 구간. null 이면 전체 */
    FileData open(String key, FileRange range);
}
