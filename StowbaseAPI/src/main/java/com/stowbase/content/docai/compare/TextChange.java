package com.stowbase.content.docai.compare;

import java.util.List;

/** 바뀐 곳 하나 — 앞뒤로 바뀌지 않은 글을 조금 붙인 조각들 */
public record TextChange(List<Segment> segments) {

    public TextChange {
        segments = List.copyOf(segments);
    }

    public enum Type {
        EQUAL,
        DELETED,
        INSERTED
    }

    public record Segment(Type type, String text) {}
}
