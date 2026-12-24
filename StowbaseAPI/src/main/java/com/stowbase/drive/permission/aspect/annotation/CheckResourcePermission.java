package com.stowbase.drive.permission.aspect.annotation;

import com.stowbase.drive.permission.aspect.enums.DeletePermissionMode;
import com.stowbase.drive.permission.enums.SharePermissionType;
import java.lang.annotation.*;

@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Repeatable(CheckResourcePermissions.class)
public @interface CheckResourcePermission {
    SharePermissionType value();

    String sharedByUserSeq() default "";

    String resourceSeq() default "";

    String shareSeq() default "";

    DeletePermissionMode isDelete() default DeletePermissionMode.NO_DELETE;
}
