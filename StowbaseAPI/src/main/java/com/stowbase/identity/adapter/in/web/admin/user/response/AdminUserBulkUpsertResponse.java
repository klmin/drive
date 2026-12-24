package com.stowbase.identity.adapter.in.web.admin.user.response;

import java.util.List;

public record AdminUserBulkUpsertResponse(int insertedCount, int updatedCount, List<InsertedUser> insertedUsers) {
    public record InsertedUser(String userId, int userSeq) {}
}
