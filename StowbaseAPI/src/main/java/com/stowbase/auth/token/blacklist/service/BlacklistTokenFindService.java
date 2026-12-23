package com.stowbase.auth.token.blacklist.service;

import com.stowbase.auth.token.blacklist.query.BlacklistFindQuery;

public interface BlacklistTokenFindService {
    boolean existsByTokenHash(BlacklistFindQuery query);
}
