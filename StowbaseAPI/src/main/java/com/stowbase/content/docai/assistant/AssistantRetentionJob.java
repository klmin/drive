package com.stowbase.content.docai.assistant;

import com.stowbase.common.scheduler.constants.SchedulerConstant;
import com.stowbase.content.docai.config.DocumentAiProperty;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 마지막 턴 뒤 보존 기간이 지난 대화를 지운다 — 답변·출처 앞부분에 문서 내용이 담긴다(ai-assistant.md §1-3) */
@Slf4j
@Component
@RequiredArgsConstructor
public class AssistantRetentionJob {

    private final AssistantConversationRepository repository;
    private final DocumentAiProperty property;

    @Scheduled(cron = SchedulerConstant.CRON_AI_CONVERSATION_RETENTION)
    @SchedulerLock(name = SchedulerConstant.LOCK_AI_CONVERSATION_RETENTION)
    public void run() {
        int deleted = repository.deleteUpdatedBefore(
                Instant.now().minus(property.assistant().retention()));
        if (deleted > 0) {
            log.info("[AssistantRetention] deleted {} conversations", deleted);
        }
    }
}
