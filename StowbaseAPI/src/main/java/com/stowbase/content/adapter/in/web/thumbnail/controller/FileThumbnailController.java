package com.stowbase.content.adapter.in.web.thumbnail.controller;

import com.stowbase.common.annotation.AnonymousAccessible;
import com.stowbase.content.adapter.in.web.thumbnail.usecase.FileThumbnailUseCase;
import com.stowbase.content.thumbnail.model.Thumbnail;
import com.stowbase.drive.adapter.in.web.file.request.FileViewRequest;
import com.stowbase.drive.permission.aspect.annotation.CheckResourcePermission;
import com.stowbase.drive.permission.aspect.enums.DeletePermissionMode;
import com.stowbase.drive.permission.enums.SharePermissionType;
import com.stowbase.identity.security.CustomUserDetails;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RequiredArgsConstructor
@RestController
@RequestMapping("/api/v1/files/{resourceSeq}/thumbnail")
@Tag(name = "Files")
public class FileThumbnailController {

    private final FileThumbnailUseCase fileThumbnailUseCase;

    @Operation(
            summary = "Get a file thumbnail",
            description =
                    "Returns a JPEG thumbnail of an image or the first page of a PDF. 202 means it is being generated, so retry shortly; 204 means the file has no thumbnail.")
    @GetMapping
    @AnonymousAccessible
    @CheckResourcePermission(value = SharePermissionType.VIEW, isDelete = DeletePermissionMode.ANY)
    public ResponseEntity<byte[]> thumbnail(
            FileViewRequest request, @AuthenticationPrincipal CustomUserDetails details) {
        return toResponse(fileThumbnailUseCase.find(request.resourceSeq(), request.ss(), details.getUserSeq()));
    }

    /** 브라우저가 매번 확인하게 한다(no-cache) — 권한을 잃으면 저장해 둔 것도 보이지 않는다 */
    private static ResponseEntity<byte[]> toResponse(Thumbnail thumbnail) {
        return switch (thumbnail.status()) {
            case READY ->
                ResponseEntity.ok()
                        .contentType(MediaType.IMAGE_JPEG)
                        .cacheControl(CacheControl.noCache().cachePrivate())
                        .eTag(thumbnail.etag())
                        .body(thumbnail.image());
            case PENDING -> ResponseEntity.accepted().build();
            case UNAVAILABLE -> ResponseEntity.noContent().build();
        };
    }
}
