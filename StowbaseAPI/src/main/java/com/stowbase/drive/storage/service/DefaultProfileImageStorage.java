package com.stowbase.drive.storage.service;

import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.common.file.model.FileData;
import com.stowbase.common.file.model.FileRange;
import com.stowbase.drive.storage.exception.StorageException;
import com.stowbase.identity.user.exception.UserErrorCode;
import com.stowbase.identity.user.profile.ProfileImageStorage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

@Slf4j
@Component
@RequiredArgsConstructor
class DefaultProfileImageStorage implements ProfileImageStorage {

    private final StorageService storageService;

    @Override
    public void upload(MultipartFile image, String key) {
        try {
            storageService.upload(image, key);
        } catch (StorageException e) {
            log.error("[ProfileImageStorage upload fail] : storageKey : {}", key, e);
            throw ApiRuntimeException.type(UserErrorCode.PROFILE_UPLOAD_FAIL);
        }
    }

    @Override
    public void delete(String key) {
        try {
            storageService.delete(key);
        } catch (StorageException e) {
            log.error("[ProfileImageStorage delete fail] : storageKey : {}", key, e);
            throw ApiRuntimeException.type(UserErrorCode.PROFILE_DELETE_FAIL);
        }
    }

    @Override
    public FileData open(String key, FileRange range) {
        return storageService.getFileData(key, range);
    }
}
