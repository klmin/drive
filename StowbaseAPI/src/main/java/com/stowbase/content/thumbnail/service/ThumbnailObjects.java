package com.stowbase.content.thumbnail.service;

import com.stowbase.content.thumbnail.repository.ThumbnailRepository;
import com.stowbase.drive.cleanup.storage.service.DerivedObjects;
import java.util.Collection;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class ThumbnailObjects implements DerivedObjects {

    private final ThumbnailRepository repository;

    @Override
    public List<String> release(Collection<String> sourceKeys) {
        return repository.deleteAll(sourceKeys).stream()
                .map(ThumbnailStorage::keyOf)
                .toList();
    }
}
