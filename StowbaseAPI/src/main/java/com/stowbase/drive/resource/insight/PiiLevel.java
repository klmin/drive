package com.stowbase.drive.resource.insight;

/** 파일 등급 — 공유 경고는 HIGH 만 대상이다(docs/design/pii-detection.md §2-2) */
public enum PiiLevel {
    NONE,
    LOW,
    HIGH
}
