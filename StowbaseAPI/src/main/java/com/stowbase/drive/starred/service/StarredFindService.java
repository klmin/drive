package com.stowbase.drive.starred.service;

import com.stowbase.drive.starred.data.StarredResourceShareData;
import com.stowbase.drive.starred.query.StarredListQuery;
import java.util.List;

public interface StarredFindService {

    List<StarredResourceShareData> findAll(StarredListQuery query);
}
