package com.stowbase.drive.delivery;

import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.common.exception.ErrorCode;

/** {@link DeliveryGuard} 가 막은 내용 — 실패가 아니라 거절이라 다른 오류로 바꾸지 않고 그대로 돌려준다 */
public abstract class DeliveryBlockedException extends ApiRuntimeException {

    protected DeliveryBlockedException(ErrorCode code) {
        super(code);
    }
}
