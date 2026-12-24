package com.stowbase.identity.superadmin.loginsetting.service;

import com.stowbase.identity.superadmin.loginsetting.data.SuperAdminLoginSettingData;
import com.stowbase.identity.superadmin.loginsetting.repository.SuperAdminLoginSettingQueryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DefaultSuperAdminLoginSettingFindService implements SuperAdminLoginSettingFindService {

    private final SuperAdminLoginSettingQueryRepository repository;

    @Override
    public SuperAdminLoginSettingData find() {
        return repository.find();
    }
}
