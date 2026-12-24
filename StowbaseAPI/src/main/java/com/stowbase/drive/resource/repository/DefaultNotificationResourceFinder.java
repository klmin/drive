package com.stowbase.drive.resource.repository;

import static com.stowbase.jooq.Tables.TB_RESOURCE;
import static org.jooq.impl.DSL.row;

import com.stowbase.notification.resource.NotificationResource;
import com.stowbase.notification.resource.NotificationResourceFinder;
import java.util.Collection;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class DefaultNotificationResourceFinder implements NotificationResourceFinder {

    private final DSLContext dsl;

    @Override
    public List<NotificationResource> findAll(Collection<NotificationResource.Key> keys) {
        if (keys.isEmpty()) {
            return List.of();
        }
        var r = TB_RESOURCE;
        return dsl.select(r.USER_SEQ, r.RESOURCE_SEQ, r.RESOURCE_TYPE, r.RESOURCE_NAME, r.EXT)
                .from(r)
                .where(row(r.USER_SEQ, r.RESOURCE_SEQ)
                        .in(keys.stream()
                                .map(key -> row(key.ownerUserSeq(), key.resourceSeq()))
                                .toList()))
                .fetch(found -> new NotificationResource(
                        new NotificationResource.Key(found.get(r.USER_SEQ), found.get(r.RESOURCE_SEQ)),
                        found.get(r.RESOURCE_TYPE).toNotificationType(),
                        found.get(r.RESOURCE_NAME),
                        found.get(r.EXT)));
    }
}
