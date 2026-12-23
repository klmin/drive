package com.stowbase.starred.service;

import com.stowbase.starred.data.StarredResourceShareData;
import com.stowbase.starred.query.StarredListQuery;

import java.util.List;


public interface StarredFindService {
    
    List<StarredResourceShareData> findAll(StarredListQuery query);
}
