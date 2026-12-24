package com.stowbase.identity.user.repository;

import org.jooq.Condition;
import org.jooq.Field;

/** 사용자 조회에 붙이는 공유 관계 조건 — 공유를 가진 모듈이 구현한다. 사용자 수만큼 번호를 주고받지 않게 한 쿼리로 합친다 */
public interface SharePartnerCondition {

    /** {@code userSeq} 가 {@code me} 에게 공유했거나 {@code me} 에게서 공유받은 사용자인지 */
    Condition isPartnerOf(Field<Integer> userSeq, int me);
}
