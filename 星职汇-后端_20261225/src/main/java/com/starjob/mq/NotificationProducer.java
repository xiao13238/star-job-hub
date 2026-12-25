package com.starjob.mq;

import com.starjob.common.Constants;
import com.starjob.service.NotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

/**
 * 通知消息生产者：报名成功 / 审核通过 / 驳回 / 岗位下架 时异步发送。
 * MQ 不可用时不阻断主业务，降级直接写入站内通知表。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class NotificationProducer {

    private final RabbitTemplate rabbitTemplate;
    private final NotificationService notificationService;

    public void sendNotice(NoticeEvent event, String routingKey) {
        try {
            log.debug("发送通知消息：{} -> {}", routingKey, event);
            rabbitTemplate.convertAndSend(Constants.NOTICE_EXCHANGE, routingKey, event);
        } catch (Exception e) {
            // 消息中间件异常不能让报名/审核事务整体失败：降级为同步落库
            log.warn("MQ 发送失败，通知降级直接入库：{}，原因：{}", routingKey, e.getMessage());
            saveFallback(event);
        }
    }

    private void saveFallback(NoticeEvent event) {
        try {
            notificationService.saveNotice(
                    event.getUserId(), event.getType(), event.getTitle(),
                    event.getContent(), event.getRefType(), event.getRefId());
        } catch (Exception ex) {
            log.error("通知降级入库失败：{}", ex.getMessage(), ex);
        }
    }
}
