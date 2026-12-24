package com.stowbase.identity.security;

import com.stowbase.common.exception.ErrorCode;
import com.stowbase.common.security.TenantContext;
import com.stowbase.common.valid.StowbaseAssert;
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
