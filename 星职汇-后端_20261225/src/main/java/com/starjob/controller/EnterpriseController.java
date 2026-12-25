package com.starjob.controller;

import com.starjob.common.Result;
import com.starjob.dto.JobSaveRequest;
import com.starjob.dto.ReviewRequest;
import com.starjob.entity.Application;
import com.starjob.entity.Job;
import com.starjob.security.SecurityUtil;
import com.starjob.service.ApplicationService;
import com.starjob.service.JobService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import javax.validation.Valid;
import java.util.List;

/**
 * 企业端：岗位发布/编辑/下架、报名记录、审核
 */
@RestController
@RequestMapping("/enterprise")
@RequiredArgsConstructor
public class EnterpriseController {

    private final JobService jobService;
    private final ApplicationService applicationService;

    /** 我发布的岗位列表 */
    @GetMapping("/jobs")
    public Result<List<Job>> myJobs() {
        return Result.success(jobService.myJobs(SecurityUtil.currentUserId()));
    }

    /** 发布岗位 */
    @PostMapping("/job")
    public Result<Long> publish(@Valid @RequestBody JobSaveRequest req) {
        return Result.success(jobService.publish(SecurityUtil.currentUserId(), req));
    }

    /** 编辑岗位 */
    @PutMapping("/job")
    public Result<Void> update(@Valid @RequestBody JobSaveRequest req) {
        jobService.update(SecurityUtil.currentUserId(), req);
        return Result.success();
    }

    /** 下架岗位 */
    @PostMapping("/job/{id}/offline")
    public Result<Void> offline(@PathVariable Long id) {
        jobService.offline(SecurityUtil.currentUserId(), id);
        return Result.success();
    }

    /** 查看本企业岗位的报名记录 */
    @GetMapping("/applications")
    public Result<List<Application>> applications(@RequestParam(required = false) String status) {
        return Result.success(applicationService.enterpriseApplications(SecurityUtil.currentUserId(), status));
    }

    /** 审核：通过 / 驳回（驳回必填原因） */
    @PostMapping("/review")
    public Result<Void> review(@Valid @RequestBody ReviewRequest req) {
        applicationService.review(SecurityUtil.currentUserId(), req);
        return Result.success();
    }
}
