package com.starjob.controller;

import com.starjob.common.Result;
import com.starjob.dto.ReportCreateRequest;
import com.starjob.security.SecurityUtil;
import com.starjob.service.ModerationService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 学生端：岗位举报
 */
@RestController
@RequestMapping("/student")
@RequiredArgsConstructor
public class StudentReportController {

    private final ModerationService moderationService;

    @PostMapping("/reports")
    public Result<Void> report(@RequestBody ReportCreateRequest req) {
        moderationService.createReport(SecurityUtil.currentUserId(), req);
        return Result.success();
    }
}
