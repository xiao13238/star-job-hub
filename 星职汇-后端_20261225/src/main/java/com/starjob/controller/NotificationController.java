package com.starjob.controller;

import com.starjob.common.Result;
import com.starjob.entity.Notification;
import com.starjob.security.SecurityUtil;
import com.starjob.service.NotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 站内通知
 */
@RestController
@RequestMapping("/notification")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationService notificationService;

    /** 我的通知列表，可按是否已读筛选 */
    @GetMapping("/list")
    public Result<List<Notification>> list(@RequestParam(required = false) Integer isRead) {
        return Result.success(notificationService.listMy(SecurityUtil.currentUserId(), isRead));
    }

    /** 标记已读 */
    @PostMapping("/{id}/read")
    public Result<Void> read(@PathVariable Long id) {
        notificationService.markRead(id, SecurityUtil.currentUserId());
        return Result.success();
    }
}
