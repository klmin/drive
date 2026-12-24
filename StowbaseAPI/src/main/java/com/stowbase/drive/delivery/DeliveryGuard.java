package com.stowbase.drive.delivery;

import com.stowbase.drive.resource.data.ResourceHierarchyData;
import java.util.Collection;
import java.util.List;

/**
 * 파일 내용을 내보내거나 복사하기 전의 검사 — 내용을 검사하는 모듈이 구현한다.
 * 토큰을 주기 전·스트림을 열기 전에 불러 분명한 오류({@link DeliveryBlockedException})로 거절한다(중간에 끊긴 zip 이 나가지 않게).
 */
public interface DeliveryGuard {

    /** 내보낼 내용 — 이름은 거절 안내용 */
    record Content(String storageKey, String name) {

        /** 묶음(zip) 대상 중 파일만 — 폴더는 내용이 없다 */
        public static List<Content> files(List<ResourceHierarchyData> hierarchy) {
            return hierarchy.stream()
                    .filter(r -> !r.getIsFolder() && r.getResourceSaveName() != null)
                    .map(r -> new Content(r.getResourceSaveName(), r.getResourceName()))
                    .toList();
        }
    }

    /**
     * @param ownerUserSeq 정책을 볼 테넌트의 사용자 — 파일 주인(여러 주인이 섞인 묶음은 요청자)
     */
    void checkDeliverable(int ownerUserSeq, Collection<Content> contents);

    default void checkDeliverable(int ownerUserSeq, String storageKey, String name) {
        checkDeliverable(ownerUserSeq, List.of(new Content(storageKey, name)));
    }

    /** 서버 안 복사(파일 복사·버전 복원)의 원본 */
    void checkCopyable(String storageKey);
}
