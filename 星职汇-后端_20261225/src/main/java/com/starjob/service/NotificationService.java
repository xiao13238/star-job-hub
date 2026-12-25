package com.starjob.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.starjob.entity.Notification;
import com.starjob.mapper.NotificationMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 站内通知业务
 */
@Service
@RequiredArgsConstructor
public class NotificationService {

    private final NotificationMapper notificationMapper;

    /** 保存通知（MQ 监听器回调落库） */
    public void saveNotice(Long userId, String type, String title, String content,
                           String refType, Long refId) {
        Notification n = new Notification();
        n.setUserId(userId);
        n.setType(type);
        n.setTitle(title);
        n.setContent(content);
        n.setRefType(refType);
        n.setRefId(refId);
        n.setIsRead(0);
        n.setCreateTime(LocalDateTime.now());
        notificationMapper.insert(n);
    }

    /** 我的通知列表 */
    public List<Notification> listMy(Long userId, Integer isRead) {
        LambdaQueryWrapper<Notification> q = new LambdaQueryWrapper<>();
        q.eq(Notification::getUserId, userId);
        if (isRead != null) {
            q.eq(Notification::getIsRead, isRead);
        }
        q.orderByDesc(Notification::getCreateTime);
        return notificationMapper.selectList(q);
    }

    /** 标记已读（只能操作自己的通知） */
    public void markRead(Long id, Long userId) {
        Notification n = notificationMapper.selectById(id);
        if (n != null && n.getUserId().equals(userId)) {
            n.setIsRead(1);
            notificationMapper.updateById(n);
        }
    }
}
