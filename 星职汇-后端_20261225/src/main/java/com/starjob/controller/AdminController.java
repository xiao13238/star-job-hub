package com.starjob.controller;

import com.starjob.common.Result;
import com.starjob.entity.Job;
import com.starjob.entity.SysUser;
import com.starjob.security.SecurityUtil;
import com.starjob.service.AdminService;
import com.starjob.service.JobService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 管理员端：用户管理、岗位审核、异常岗位处理
 */
@RestController
@RequestMapping("/admin")
@RequiredArgsConstructor
public class AdminController {

    private final AdminService adminService;
    private final JobService jobService;

    @GetMapping("/users")
    public Result<List<SysUser>> users(@RequestParam(required = false) String role) {
        return Result.success(adminService.listUsers(role));
    }

    @PostMapping("/user/{id}/toggle-status")
    public Result<Void> toggleStatus(@PathVariable Long id) {
        adminService.toggleStatus(id);
        return Result.success();
    }

    // ---------------- 岗位审核 ----------------

    /** 岗位审核列表：status=PENDING 待审核 / ONLINE 已通过 / REJECTED 已驳回，不传为全部 */
    @GetMapping("/jobs")
    public Result<List<Job>> jobs(@RequestParam(required = false) String status) {
        return Result.success(jobService.adminJobs(status));
    }

    /** 审核通过：岗位上架 */
    @PostMapping("/job/{id}/approve")
    public Result<Void> approve(@PathVariable Long id,
                                @RequestParam(required = false) String remark) {
        jobService.audit(id, true, remark, SecurityUtil.currentUserId());
        return Result.success();
    }

    /** 审核驳回：必须填写原因，岗位退回企业修改 */
    @PostMapping("/job/{id}/reject")
    public Result<Void> reject(@PathVariable Long id,
                               @RequestParam(required = false) String remark) {
        jobService.audit(id, false, remark, SecurityUtil.currentUserId());
        return Result.success();
    }

    // ---------------- 异常岗位监管 ----------------

    @GetMapping("/jobs/suspicious")
    public Result<List<Job>> suspicious() {
        return Result.success(adminService.listSuspiciousJobs());
    }

    @PostMapping("/job/{id}/offline")
    public Result<Void> forceOffline(@PathVariable Long id) {
        adminService.forceOffline(id);
        return Result.success();
    }
}
