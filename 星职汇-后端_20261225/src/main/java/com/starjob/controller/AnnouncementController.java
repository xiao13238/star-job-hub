package com.starjob.controller;

import com.starjob.common.Result;
import com.starjob.entity.Announcement;
import com.starjob.service.ModerationService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 安全公告（登录用户均可查看已发布内容）
 */
@RestController
@RequestMapping("/announcements")
@RequiredArgsConstructor
public class AnnouncementController {

    private final ModerationService moderationService;

    @GetMapping("/published")
    public Result<List<Announcement>> published() {
        return Result.success(moderationService.publishedAnnouncements());
    }
}
