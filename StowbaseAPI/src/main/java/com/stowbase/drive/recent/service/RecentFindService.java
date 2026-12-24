package com.stowbase.drive.recent.service;

import com.stowbase.drive.recent.data.RecentResourceShareData;
import com.stowbase.drive.recent.query.RecentListQuery;
import java.util.List;

public interface RecentFindService {

    List<RecentResourceShareData> findAll(RecentListQuery query);
}
