package com.stowbase.identity.auth.token.blacklist.service;

import com.stowbase.identity.auth.token.blacklist.query.BlacklistFindQuery;

public interface BlacklistTokenFindService {
    boolean existsByTokenHash(BlacklistFindQuery query);
}
