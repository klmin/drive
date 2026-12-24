package com.stowbase.drive.resource.insight;

import org.jooq.Condition;
import org.jooq.Field;

/** 파일의 지금 내용에 찾는 분류가 붙어 있다 — 요청자의 보기 권한은 쿼리가 따로 건다 */
@FunctionalInterface
public interface LabelCondition {

    Condition matches(Field<Integer> userSeq, Field<Long> resourceSeq);
}
