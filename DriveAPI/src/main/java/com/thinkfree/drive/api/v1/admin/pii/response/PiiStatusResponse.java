package com.thinkfree.drive.api.v1.admin.pii.response;

import com.thinkfree.drive.pii.policy.PiiSharePolicy;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Map;

/**
 * @param available    서버에서 탐지를 쓸 수 있는지(drive.document.enabled — 문서 AI 의 추출 파이프라인을 쓴다)
 * @param lowThreshold 휴대전화·이메일이 이만큼 이상이면 LOW — 서버 설정(drive.pii.low-threshold)
 * @param files        휴지통 밖 파일 수 — 지금 내용의 등급별(NONE·LOW·HIGH·UNSCANNED). available 일 때만
 */
public record PiiStatusResponse(
        boolean available,
        boolean scanEnabled,
        PiiSharePolicy sharePolicy,

        @Schema(
                description =
                        "A file counts as LOW when it holds at least this many phone numbers and email addresses together. Server setting.")
        int lowThreshold,

        @Schema(
                description =
                        "File counts by the level of their current content: NONE, LOW, HIGH, UNSCANNED. Files in the trash are not counted.")
        Map<String, Long> files) {}
