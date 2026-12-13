package com.thinkfree.drive.application.resource.info;

import com.thinkfree.drive.pii.detect.PiiLevel;
import com.thinkfree.drive.pii.detect.PiiType;

import java.util.Map;

/**
 * 지금 내용의 민감정보 탐지 결과(상세 패널) — 값(번호)은 없다.
 *
 * @param firstPage 처음 찾은 쪽(고위험이 있으면 그 쪽). 쪽 개념이 없는 형식이면 null
 * @param truncated 본문이 길어 앞부분만 검사했다
 */
public record ResourcePiiInfo(PiiLevel level, Map<PiiType, Integer> counts, Integer firstPage, boolean truncated) {
}
