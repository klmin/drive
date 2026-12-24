package com.stowbase.drive.share.target.repository;

import static com.stowbase.jooq.Tables.TB_SHARE_TARGET;
import static org.jooq.impl.DSL.select;

import com.stowbase.identity.user.repository.SharePartnerCondition;
import org.jooq.Condition;
import org.jooq.Field;
import org.springframework.stereotype.Repository;

@Repository
class DefaultSharePartnerCondition implements SharePartnerCondition {

    @Override
    public Condition isPartnerOf(Field<Integer> userSeq, int me) {
        return userSeq.in(select(TB_SHARE_TARGET.SHARED_BY_USER_SEQ)
                        .from(TB_SHARE_TARGET)
                        .where(TB_SHARE_TARGET.USER_SEQ.eq(me)))
                .or(userSeq.in(select(TB_SHARE_TARGET.USER_SEQ)
                        .from(TB_SHARE_TARGET)
                        .where(TB_SHARE_TARGET.SHARED_BY_USER_SEQ.eq(me))));
    }
}
