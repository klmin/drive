package com.stowbase.content.docai.compare;

import java.time.Duration;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

/** 한 서버에서 동시에 비교하는 자리 — 사용자마다 하나라, 한 사람이 느린 파일로 자리를 다 차지하지 못한다 */
final class CompareSlots {

    private final int max;
    private final long timeoutNanos;
    private final Set<Integer> running = new HashSet<>();
    private final ReentrantLock lock = new ReentrantLock();
    private final Condition released = lock.newCondition();

    CompareSlots(int max, Duration timeout) {
        this.max = max;
        this.timeoutNanos = timeout.toNanos();
    }

    /** @return 기다려도 자리가 나지 않으면 false. true 면 끝난 뒤 {@link #release} 로 돌려준다 */
    boolean acquire(int userSeq) {
        lock.lock();
        try {
            long left = timeoutNanos;
            while (running.size() >= max || running.contains(userSeq)) {
                if (left <= 0) {
                    return false;
                }
                left = released.awaitNanos(left);
            }
            return running.add(userSeq);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } finally {
            lock.unlock();
        }
    }

    void release(int userSeq) {
        lock.lock();
        try {
            running.remove(userSeq);
            released.signalAll();
        } finally {
            lock.unlock();
        }
    }
}
