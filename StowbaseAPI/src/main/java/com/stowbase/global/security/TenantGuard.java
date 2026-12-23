package com.stowbase.global.security;

import com.stowbase.global.exception.ErrorCode;
import com.stowbase.valid.StowbaseAssert;
import java.util.function.Supplier;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class TenantGuard {

    public static boolean isOwnedByCurrentTenant(int tenantSeq) {
        return TenantContext.getOrThrow() == tenantSeq;
    }

    public static void verifyOwnership(int tenantSeq, ErrorCode errorCode) {
        StowbaseAssert.throwIfTrue(!isOwnedByCurrentTenant(tenantSeq), errorCode);
    }

    public static void verifyOwnership(int tenantSeq, Supplier<? extends RuntimeException> exceptionSupplier) {
        if (!isOwnedByCurrentTenant(tenantSeq)) {
            throw exceptionSupplier.get();
        }
    }
}
