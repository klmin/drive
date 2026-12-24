package com.stowbase.drive.resource.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.stowbase.common.RepositoryTest;
import com.stowbase.drive.resource.entity.Resource;
import com.stowbase.drive.resource.enums.ResourceType;
import com.stowbase.notification.resource.NotificationResource;
import com.stowbase.notification.resource.NotificationResource.Key;
import com.stowbase.notification.resource.NotificationResourceFinder;
import com.stowbase.notification.resource.NotificationResourceType;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

@DisplayName("알림에 표시할 파일·폴더 조회")
class DefaultNotificationResourceFinderTest extends RepositoryTest {

    private static final int OWNER = 910001;
    private static final int OTHER_OWNER = 910002;

    @Autowired
    private NotificationResourceFinder finder;

    @Autowired
    private ResourceRepository resourceRepository;

    @Test
    @DisplayName("여러 소유자의 파일·폴더를 한 번에 찾고, 소유자가 다르거나 없는 번호는 뺀다")
    void findsByOwnerAndResource() {
        long file = save(OWNER, ResourceType.FILE, "notice.txt", "txt");
        long folder = save(OTHER_OWNER, ResourceType.FOLDER, "docs", null);

        var found = finder.findAll(List.of(
                new Key(OWNER, file),
                new Key(OTHER_OWNER, folder),
                new Key(OTHER_OWNER, file),
                new Key(OWNER, Long.MAX_VALUE)));

        assertThat(found)
                .containsExactlyInAnyOrder(
                        new NotificationResource(
                                new Key(OWNER, file), NotificationResourceType.FILE, "notice.txt", "txt"),
                        new NotificationResource(
                                new Key(OTHER_OWNER, folder), NotificationResourceType.FOLDER, "docs", null));
    }

    @Test
    @DisplayName("찾을 것이 없으면 조회하지 않고 빈 목록을 준다")
    void emptyKeys() {
        assertThat(finder.findAll(List.of())).isEmpty();
    }

    private long save(int owner, ResourceType type, String name, String ext) {
        Resource resource = Resource.builder()
                .userSeq(owner)
                .ownerSeq(owner)
                .latestOwnerSeq(owner)
                .resourceType(type)
                .resourceName(name)
                .originalFileName(name)
                .fullPathSeq("/")
                .fullPath("/" + name)
                .copyNumber(0)
                .ext(ext)
                .sizeByte(5L)
                .versionRegisterDate(Instant.now())
                .registerUserSeq(owner)
                .build();
        resourceRepository.save(resource);
        return resource.getResourceSeq();
    }
}
