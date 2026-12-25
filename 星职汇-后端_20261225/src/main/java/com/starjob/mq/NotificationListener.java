package com.starjob.mq;

import com.starjob.common.Constants;
import com.starjob.service.NotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/**
 * 通知消息消费者：异步落库站内通知
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class NotificationListener {

    private final NotificationService notificationService;

    @RabbitListener(queues = Constants.NOTICE_QUEUE)
    public void onMessage(NoticeEvent event) {
        log.info("收到通知消息：{}", event);
        notificationService.saveNotice(
                event.getUserId(), event.getType(), event.getTitle(),
                event.getContent(), event.getRefType(), event.getRefId());
    }
}
