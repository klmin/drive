package com.thinkfree.drive.email.queue;

import com.thinkfree.drive.scheduler.annotation.ConditionalOnBatchScheduler;
import com.thinkfree.drive.scheduler.constants.SchedulerConstant;
import lombok.RequiredArgsConstructor;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@ConditionalOnBatchScheduler
public class MailQueueScheduler {

    private final MailDeliveryService deliveryService;

    @Scheduled(fixedDelayString = "${drive.mail.requeue-interval:10s}")
    @SchedulerLock(name = SchedulerConstant.LOCK_MAIL_REQUEUE, lockAtLeastFor = "PT0S")
    public void requeueDue() {
        deliveryService.requeueDue();
    }

    @Scheduled(cron = SchedulerConstant.CRON_MAIL_CLEANUP)
    @SchedulerLock(name = SchedulerConstant.LOCK_MAIL_CLEANUP)
    public void cleanUp() {
        deliveryService.cleanUp();
    }
}
