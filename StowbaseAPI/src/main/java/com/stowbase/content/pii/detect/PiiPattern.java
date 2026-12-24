package com.stowbase.content.pii.detect;

import com.stowbase.drive.resource.insight.PiiType;
import java.util.List;

/** 유형 하나의 탐지 규칙 — 유형을 늘리려면 구현 하나를 더해 {@link PiiDetector#standard()} 에 등록한다 */
public interface PiiPattern {

    PiiType type();

    List<PiiMatch> find(CharSequence text);
}
