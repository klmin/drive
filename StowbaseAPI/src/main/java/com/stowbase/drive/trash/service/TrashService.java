package com.stowbase.drive.trash.service;

import com.stowbase.drive.trash.dto.TrashSaveDto;
import com.stowbase.drive.trash.query.TrashDeleteQuery;
import java.util.List;

public interface TrashService {

    void save(TrashSaveDto dto);

    void delete(TrashDeleteQuery dto);

    void deleteByUserSeqList(List<Integer> userSeqList);
}
