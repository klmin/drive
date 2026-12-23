package com.stowbase.sso.identity.service;

import com.stowbase.sso.identity.converter.UserSsoIdentityConverter;
import com.stowbase.sso.identity.data.UserSsoIdentityData;
import com.stowbase.sso.identity.repository.UserSsoIdentityQueryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class DefaultUserSsoIdentityFindService implements UserSsoIdentityFindService {
    
    private final UserSsoIdentityConverter userSsoIdentityConverter;
    private final UserSsoIdentityQueryRepository userSsoIdentityQueryRepository;

    @Override
    public UserSsoIdentityData findWithUser(int ssoProviderSeq, int tenantSeq, String subject) {
        var query = userSsoIdentityConverter.toSsoIdentityFindQuery(ssoProviderSeq, tenantSeq, subject);
        return userSsoIdentityQueryRepository.findWithUser(query);
    }

    @Override
    public boolean isLinkedToProvider(int userSeq, int ssoProviderSeq) {
        return userSsoIdentityQueryRepository.existsByUserAndProvider(userSeq, ssoProviderSeq);
    }
}
