package com.stowbase.drive.permission.aspect.annotation;

import com.stowbase.drive.permission.enums.SharePermissionType;
import java.lang.annotation.*;

@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface CheckSharePermission {
    SharePermissionType value() default SharePermissionType.SHARE;

    String sharedByUserSeq() default "";

    String shareSeq() default "";

    boolean isCheckShareSeq() default true;
}
