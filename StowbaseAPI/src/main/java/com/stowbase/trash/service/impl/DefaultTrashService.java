package com.stowbase.trash.service.impl;

import com.stowbase.trash.converter.TrashConverter;
import com.stowbase.trash.dto.TrashSaveDto;
import com.stowbase.trash.exception.TrashErrorCode;
import com.stowbase.trash.query.TrashDeleteQuery;
import com.stowbase.trash.repository.TrashRepository;
import com.stowbase.trash.service.TrashService;
import com.stowbase.valid.StowbaseAssert;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional
@Slf4j
public class DefaultTrashService implements TrashService {
    
    private final TrashRepository trashRepository;
    private final TrashConverter trashConverter;

    @Override
    public void save(TrashSaveDto dto) {
        var entity = trashConverter.toSaveTrash(dto);
        trashRepository.save(entity);
    }

    @Override
    public void delete(TrashDeleteQuery query) {
        var result = trashRepository.delete(query);
        StowbaseAssert.throwIfZero(result, TrashErrorCode.DELETE_FAIL);
    }
    
    @Override
    public void deleteByUserSeqList(List<Integer> userSeqList) {
        var result = trashRepository.deleteByUserSeqList(userSeqList);
        log.info("[휴지통 삭제 : {}건]", result);
    }
}
