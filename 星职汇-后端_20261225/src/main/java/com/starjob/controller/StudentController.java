package com.starjob.controller;

import com.starjob.common.Result;
import com.starjob.dto.ProfileRequest;
import com.starjob.entity.Application;
import com.starjob.entity.StudentProfile;
import com.starjob.security.SecurityUtil;
import com.starjob.service.ApplicationService;
import com.starjob.service.ProfileService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 学生端：求职意向、报名、取消报名、我的报名
 */
@RestController
@RequestMapping("/student")
@RequiredArgsConstructor
public class StudentController {

    private final ProfileService profileService;
    private final ApplicationService applicationService;

    /** 查看我的求职意向 */
    @GetMapping("/profile")
    public Result<StudentProfile> profile() {
        return Result.success(profileService.getByStudent(SecurityUtil.currentUserId()));
    }

    /** 保存 / 更新求职意向 */
    @PutMapping("/profile")
    public Result<Void> saveProfile(@RequestBody ProfileRequest req) {
        profileService.saveProfile(SecurityUtil.currentUserId(), req);
        return Result.success();
    }

    /** 报名岗位 */
    @PostMapping("/apply/{jobId}")
    public Result<Void> apply(@PathVariable Long jobId) {
        applicationService.apply(SecurityUtil.currentUserId(), jobId);
        return Result.success();
    }

    /** 取消自己的报名（审核前） */
    @PostMapping("/application/{id}/cancel")
    public Result<Void> cancel(@PathVariable Long id) {
        applicationService.cancel(SecurityUtil.currentUserId(), id);
        return Result.success();
    }

    /** 我的报名记录（可按状态筛选：待审核/已通过/已驳回/已取消/已截止） */
    @GetMapping("/applications")
    public Result<List<Application>> myApplications(@RequestParam(required = false) String status) {
        return Result.success(applicationService.myApplications(SecurityUtil.currentUserId(), status));
    }
}
