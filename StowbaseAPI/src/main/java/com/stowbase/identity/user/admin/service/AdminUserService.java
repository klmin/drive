package com.stowbase.identity.user.admin.service;

import com.stowbase.identity.user.admin.dto.AdminUserBulkUpdateDto;
import com.stowbase.identity.user.admin.dto.AdminUserSaveDto;
import com.stowbase.identity.user.admin.result.AdminUserInsertResult;
import com.stowbase.identity.user.query.UserDeleteMarkQuery;
import com.stowbase.platform.license.service.LicenseService.SeatPolicy;
import java.util.List;

public interface AdminUserService {

    List<AdminUserInsertResult> registerAll(List<AdminUserSaveDto> saveDtos, SeatPolicy seatPolicy);

    List<AdminUserInsertResult> upsertAll(
            List<AdminUserSaveDto> inserts, List<AdminUserBulkUpdateDto> updates, SeatPolicy seatPolicy);

    void restoreUser(int userSeq);

    void markUsersAsDeleted(UserDeleteMarkQuery query);
}
