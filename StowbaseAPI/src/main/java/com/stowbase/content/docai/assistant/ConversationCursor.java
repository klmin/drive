package com.stowbase.content.docai.assistant;

import java.time.Instant;

/** 대화 목록 커서 — 마지막 턴 시각 내림차순, 같으면 seq 내림차순 */
public record ConversationCursor(Instant updatedAt, long conversationSeq) {}
