package com.stowbase.drive.trash.service;

import com.stowbase.drive.trash.data.TrashData;
import com.stowbase.drive.trash.query.TrashListQuery;
import java.util.List;

public interface TrashFindService {

    List<TrashData> findAll(TrashListQuery query);
}
