package com.stowbase.identity.user.cleanup;

import java.util.List;

/**
 * 사용자 영구 삭제 때 모듈이 가진 사용자 데이터를 지운다. 사용자 행을 잠근 삭제 트랜잭션 안에서 불리고, 예외를 던지면 삭제 전체가 되돌아간다.
 * 모듈 사이 실행 순서는 정해 두지 않는다.
 */
public interface UserDataCleaner {

    void deleteByUsers(List<Integer> userSeqList);
}
