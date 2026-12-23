package com.stowbase.recent.service;

import com.stowbase.recent.data.RecentResourceShareData;
import com.stowbase.recent.query.RecentListQuery;

import java.util.List;

public interface RecentFindService {
    
    List<RecentResourceShareData> findAll(RecentListQuery query);

}



