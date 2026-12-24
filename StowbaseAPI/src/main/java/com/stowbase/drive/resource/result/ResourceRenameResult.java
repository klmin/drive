package com.stowbase.drive.resource.result;

import com.stowbase.drive.resource.util.ResourceUtil;

public record ResourceRenameResult(String name, String ext, String fullName) {
    /** 확장자는 이름이 아니라 ext 기준 */
    public static ResourceRenameResult of(String resourceName, String ext) {
        return new ResourceRenameResult(ResourceUtil.nameWithoutExtension(resourceName, ext), ext, resourceName);
    }
}
