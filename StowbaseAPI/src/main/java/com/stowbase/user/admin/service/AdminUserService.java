package com.stowbase.user.admin.service;

import com.stowbase.platform.license.service.LicenseService.SeatPolicy;
import com.stowbase.user.admin.dto.AdminUserBulkUpdateDto;
import com.stowbase.user.admin.dto.AdminUserSaveDto;
import com.stowbase.user.admin.result.AdminUserInsertResult;
import com.stowbase.user.query.UserDeleteMarkQuery;
import java.util.List;

public interface AdminUserService {

    List<AdminUserInsertResult> registerAll(List<AdminUserSaveDto> saveDtos, SeatPolicy seatPolicy);

    List<AdminUserInsertResult> upsertAll(
            List<AdminUserSaveDto> inserts, List<AdminUserBulkUpdateDto> updates, SeatPolicy seatPolicy);

    void restoreUser(int userSeq);

    void markUsersAsDeleted(UserDeleteMarkQuery query);
}
