package com.stowbase.drive.trash.service.impl;

import com.stowbase.drive.trash.data.TrashData;
import com.stowbase.drive.trash.query.TrashListQuery;
import com.stowbase.drive.trash.repository.TrashQueryRepository;
import com.stowbase.drive.trash.service.TrashFindService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DefaultTrashFindService implements TrashFindService {

    private final TrashQueryRepository trashQueryRepository;

    public List<TrashData> findAll(TrashListQuery query) {
        return trashQueryRepository.findAll(query);
    }
}
