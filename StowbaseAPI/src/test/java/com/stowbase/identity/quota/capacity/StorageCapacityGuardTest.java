package com.stowbase.identity.quota.capacity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import com.stowbase.common.exception.ApiRuntimeException;
import com.stowbase.identity.quota.exception.QuotaErrorCode;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("할당량을 늘릴 만큼 스토리지에 여유가 있는지")
class StorageCapacityGuardTest {

    private final StorageCapacityProvider provider = mock(StorageCapacityProvider.class);
    private final StorageCapacityGuard guard = new StorageCapacityGuard(provider);

    @Test
    void 남은_용량까지만_늘릴_수_있다() {
        givenAvailable(100);

        assertThat(guard.canIncrease(100)).isTrue();
        assertThat(guard.canIncrease(101)).isFalse();
    }

    @Test
    void 용량을_알_수_없는_스토리지는_항상_늘릴_수_있다() {
        given(provider.getStorageCapacity()).willReturn(StorageCapacity.unlimited());

        assertThat(guard.canIncrease(Long.MAX_VALUE)).isTrue();
    }

    @Test
    void 늘리지_않으면_스토리지를_조회하지_않는다() {
        assertThat(guard.canIncrease(0)).isTrue();
        guard.ensureCanUpdateQuota(10, 10, 0);

        verifyNoInteractions(provider);
    }

    @Test
    void 음수는_받지_않는다() {
        assertThatThrownBy(() -> guard.canIncrease(-1)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void 수정은_이미_쓴_용량을_뺀_만큼만_여유가_있으면_된다() {
        givenAvailable(100);

        assertThatCode(() -> guard.ensureCanUpdateQuota(150, 60, 50)).doesNotThrowAnyException();
        assertInsufficient(() -> guard.ensureCanUpdateQuota(151, 60, 50));
        assertInsufficient(() -> guard.ensureCanAssignQuotaIncrease(101));
    }

    private void givenAvailable(long bytes) {
        given(provider.getStorageCapacity()).willReturn(new StorageCapacity(CapacityMode.LIMITED, bytes, 1_000, 900));
    }

    private static void assertInsufficient(ThrowingCallable call) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(
                        ApiRuntimeException.class,
                        e -> assertThat(e.getCode()).isEqualTo(QuotaErrorCode.STORAGE_CAPACITY_INSUFFICIENT));
    }
}
