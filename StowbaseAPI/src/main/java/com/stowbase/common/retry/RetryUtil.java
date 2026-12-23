package com.stowbase.common.retry;

import com.stowbase.common.exception.ApiRuntimeException;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.springframework.retry.RetryContext;
import org.springframework.retry.support.RetrySynchronizationManager;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Component
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public class RetryUtil {

    public static int getRetryCount() {
        RetryContext retryContext = getRetryContext();
        return retryContext != null ? retryContext.getRetryCount() : -1;
    }

    public static RetryContext getRetryContext() {
        return RetrySynchronizationManager.getContext();
    }

    /**
     * {@link com.stowbase.common.annotation.ApiRetryable} 의 exceptionExpression 이 부르는 판정 —
     * 결정적 오류 코드(용량 부족 등)를 가진 {@link ApiRuntimeException} 이면 false.
     */
    public static boolean isRetryable(Throwable e) {
        return !(e instanceof ApiRuntimeException api && !api.getCode().isRetryable());
    }

    /** {@code @Retryable(exceptionExpression = ...)} 에 쓰는 {@link #isRetryableOutsideTransaction} 판정식 */
    public static final String ONLY_OUTSIDE_TRANSACTION =
            "T(com.stowbase.common.retry.RetryUtil).isRetryableOutsideTransaction(#root)";

    /**
     * 바깥 트랜잭션에 합류한 시도는 재시도하지 않는다 — {@link #isRetryable} + 판정 시점에 실제 트랜잭션이 없을 것.
     * <p>
     * 재시도(@EnableRetry, LOWEST_PRECEDENCE-1)는 같은 메서드의 트랜잭션(LOWEST_PRECEDENCE) 바깥이라, 메서드가 자기 트랜잭션을 열었으면
     * 판정 시점엔 그 트랜잭션이 이미 끝나 있다(시도마다 새 트랜잭션 — 재시도 의미 있음). 판정 시점에도 트랜잭션이 살아 있으면 호출부 트랜잭션에
     * 합류한 시도다 — PG 오류 뒤엔 트랜잭션이 abort 라 재시도가 다 실패하고, 업무 예외 뒤엔 공유 트랜잭션이 rollback-only 라 "성공한" 재시도도
     * 커밋 때 UnexpectedRollbackException(500)이 된다. 그 경우는 재시도 없이 바로 @Recover(오류 코드 변환)로 넘기고, 재시도는 트랜잭션을 연 쪽(UseCase)이 맡는다.
     */
    public static boolean isRetryableOutsideTransaction(Throwable e) {
        return isRetryable(e) && !TransactionSynchronizationManager.isActualTransactionActive();
    }
}
