package com.stowbase.drive.adapter.in.web.resource.similar.response;

import com.stowbase.content.docai.index.SimilarFile;
import com.stowbase.content.docai.similar.SimilarStatus;
import com.stowbase.content.docai.similar.SimilarView;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

public record ResourceSimilarResponse(
        @Schema(
                title = "Status",
                description =
                        "READY: files holds the similar documents (may be empty). NOT_INDEXED: the file is not indexed yet; try again later. UNSUPPORTED, TOO_LARGE, EXTRACTION_FAILED: the file's text cannot be compared.")
        SimilarStatus status,

        @Schema(
                title = "Similar files",
                description =
                        "Files you can view whose content is similar, most similar first. Present only when status is READY.")
        List<Item> files) {

    public record Item(
            @Schema(title = "Resource ID") long resourceSeq,

            @Schema(
                    title = "Stowbase user ID",
                    description = "User ID of the Drive that holds the file. Pass it as ss to open the file.")
            int userSeq,

            @Schema(title = "Name") String name,

            @Schema(
                    title = "Similarity",
                    description = "Cosine similarity of the two documents' content, up to 1 (same content).")
            double similarity) {

        static Item from(SimilarFile file) {
            return new Item(file.resourceSeq(), file.driveUserSeq(), file.name(), file.similarity());
        }
    }

    public static ResourceSimilarResponse from(SimilarView view) {
        return new ResourceSimilarResponse(
                view.status(), view.files().stream().map(Item::from).toList());
    }
}
