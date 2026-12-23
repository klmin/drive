package com.thinkfree.drive.upload.session.repository;

import static com.thinkfree.drive.jooq.Tables.TB_RESOURCE;
import static com.thinkfree.drive.jooq.Tables.TB_USER;

import com.thinkfree.drive.resource.enums.ResourceType;
import com.thinkfree.drive.upload.session.enums.UploadSaveType;
import com.thinkfree.drive.user.enums.UserStatus;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

/**
 * 업로드 세션·커밋 tx 의 행 잠금(docs/design/upload-session-redesign.md 규칙 8·9, §8).
 * 모두 {@code FOR NO KEY UPDATE} — 같은 행을 고치는 쪽끼리만 직렬화하고, FK 참조 INSERT(KEY SHARE)는 막지 않는다
 * (tb_user 는 tb_user_log·tb_system_config 가 참조). 엔티티를 영속성 컨텍스트에 올리지 않는다(스칼라 조회).
 */
@Repository
@RequiredArgsConstructor
public class UploadLockRepository {

    private final DSLContext dsl;

    /**
     * 사용자 행 잠금 + 용량 스냅샷.
     *
     * @param useQuotaByte   확정 사용량
     * @param totalQuotaByte 한도
     */
    public record UserQuota(long useQuotaByte, long totalQuotaByte) {
        /** 확정 사용량 + additional 이 한도를 넘는지 */
        public boolean wouldExceed(long additionalBytes) {
            return totalQuotaByte - useQuotaByte - additionalBytes < 0;
        }
    }

    /**
     * 잠근 폴더 행.
     *
     * @param resourceName 폴더 이름(결과의 parentFolderName)
     */
    public record LockedFolder(long resourceSeq, String resourceName) {}

    /** 영구 삭제된(DELETED) 사용자면 empty — 삭제를 기다렸다가 잠근 쓰기가 주인 없는 파일을 만들지 않게 */
    public Optional<UserQuota> lockUser(int userSeq) {
        return dsl.select(TB_USER.USE_QUOTA_BYTE, TB_USER.TOTAL_QUOTA_BYTE)
                .from(TB_USER)
                .where(TB_USER.USER_SEQ.eq(userSeq))
                .and(TB_USER.STATUS.ne(UserStatus.DELETED))
                .forNoKeyUpdate()
                .fetchOptional(r -> new UserQuota(nz(r.value1()), nz(r.value2())));
    }

    /**
     * 살아 있는(휴지통 아님) 폴더 행 잠금 — 이름 넘버링 직렬화 + 휴지통 이동과의 경합 차단(§3 #8·#9).
     * 휴지통으로 옮기는 쪽도 이 행을 고치므로, 잠근 뒤 본 is_delete = N 은 커밋까지 유지된다.
     */
    public Optional<LockedFolder> lockLiveFolder(int userSeq, long folderSeq) {
        return dsl.select(TB_RESOURCE.RESOURCE_SEQ, TB_RESOURCE.RESOURCE_NAME)
                .from(TB_RESOURCE)
                .where(TB_RESOURCE.USER_SEQ.eq(userSeq))
                .and(TB_RESOURCE.RESOURCE_SEQ.eq(folderSeq))
                .and(TB_RESOURCE.RESOURCE_TYPE.eq(ResourceType.FOLDER))
                .and(TB_RESOURCE.IS_DELETE.eq(false))
                .forNoKeyUpdate()
                .fetchOptional(r -> new LockedFolder(r.value1(), r.value2()));
    }

    /**
     * 덮어쓰기 대상 파일의 시작 시점 상태.
     *
     * @param storageKey 현재 저장 key — 커밋 tx 가 잠근 뒤 다시 비교하는 base key
     * @param sizeByte   현재 크기 — 진행 중 용량(reserve_byte) = 새 크기 − 이 값(0 이상)
     */
    public record FileBase(String storageKey, long sizeByte) {}

    /** 살아 있는 파일의 현재 저장 key·크기(잠금 없음) — 덮어쓰기 세션의 base key 와 진행 중 용량 계산용. */
    public Optional<FileBase> findFileBase(int userSeq, Long resourceSeq) {
        if (resourceSeq == null) {
            return Optional.empty();
        }
        return dsl.select(TB_RESOURCE.RESOURCE_SAVE_NAME, TB_RESOURCE.SIZE_BYTE)
                .from(TB_RESOURCE)
                .where(TB_RESOURCE.USER_SEQ.eq(userSeq))
                .and(TB_RESOURCE.RESOURCE_SEQ.eq(resourceSeq))
                .and(TB_RESOURCE.RESOURCE_TYPE.eq(ResourceType.FILE))
                .and(TB_RESOURCE.IS_DELETE.eq(false))
                .fetchOptional(r -> new FileBase(r.value1(), nz(r.value2())));
    }

    /**
     * 살아 있는 파일의 확장자(잠금 없음) — 버전 저장·덮어쓰기는 대상의 이름·확장자를 그대로 두고 내용만 바꾸므로
     * 매직바이트 검사는 업로드한 파일명이 아니라 이 확장자와 비교한다. 확장자가 없거나 대상이 없으면 empty.
     */
    public Optional<String> findFileExt(int userSeq, Long resourceSeq) {
        if (resourceSeq == null) {
            return Optional.empty();
        }
        return dsl.select(TB_RESOURCE.EXT)
                .from(TB_RESOURCE)
                .where(TB_RESOURCE.USER_SEQ.eq(userSeq))
                .and(TB_RESOURCE.RESOURCE_SEQ.eq(resourceSeq))
                .and(TB_RESOURCE.RESOURCE_TYPE.eq(ResourceType.FILE))
                .and(TB_RESOURCE.IS_DELETE.eq(false))
                .fetchOptional(TB_RESOURCE.EXT)
                .filter(ext -> !ext.isBlank());
    }

    /**
     * 업로드 대상이 그 드라이브에 살아 있는지(잠금 없음) — 신규는 부모 폴더(루트면 확인할 것 없음), 버전·덮어쓰기·복원은 대상 파일.
     * 세션을 열 때와 청크 파트 PUT 때의 조기 실패용 가벼운 확인. 커밋 tx 의 판정({@link #lockLiveFolder}·대상 파일 조회)과 같은
     * 조건이라 여기서 없으면 커밋도 NOT_FOUND 로 실패한다. 여기서 있어도 커밋 tx 가 잠근 뒤 다시 보므로 최종 판정은 커밋 쪽이다.
     *
     * @param userSeq 드라이브 소유자 — 공유 폴더에 올리면 공유한 사용자
     */
    public boolean isTargetLive(int userSeq, UploadSaveType saveType, Long parentFolderSeq, Long resourceSeq) {
        return switch (saveType) {
            case DUPLICATE -> parentFolderSeq == null || existsLive(userSeq, parentFolderSeq, ResourceType.FOLDER);
            case VERSION, OVERWRITE, RESTORE ->
                resourceSeq != null && existsLive(userSeq, resourceSeq, ResourceType.FILE);
        };
    }

    /** 살아 있는(휴지통 아님) 리소스인지(잠금 없음). */
    public boolean existsLive(int userSeq, long resourceSeq, ResourceType type) {
        return dsl.fetchExists(dsl.selectOne()
                .from(TB_RESOURCE)
                .where(TB_RESOURCE.USER_SEQ.eq(userSeq))
                .and(TB_RESOURCE.RESOURCE_SEQ.eq(resourceSeq))
                .and(TB_RESOURCE.RESOURCE_TYPE.eq(type))
                .and(TB_RESOURCE.IS_DELETE.eq(false)));
    }

    private static long nz(Long value) {
        return value == null ? 0L : value;
    }
}
