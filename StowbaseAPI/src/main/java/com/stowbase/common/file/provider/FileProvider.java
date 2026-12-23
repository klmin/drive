package com.stowbase.common.file.provider;

import com.stowbase.common.file.domain.FileKey;
import com.stowbase.common.file.model.FileData;
import com.stowbase.common.file.model.FileMetadata;

public interface FileProvider {
    
    FileMetadata getFileMetadata(FileKey key);
    FileData getFileData(FileKey key);
}
