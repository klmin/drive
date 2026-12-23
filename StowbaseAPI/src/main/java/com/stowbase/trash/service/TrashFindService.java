package com.stowbase.trash.service;

import com.stowbase.trash.data.TrashData;
import com.stowbase.trash.query.TrashListQuery;

import java.util.List;

public interface TrashFindService {
    
    List<TrashData> findAll(TrashListQuery query);
}
