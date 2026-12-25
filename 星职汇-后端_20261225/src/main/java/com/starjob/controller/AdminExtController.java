package com.starjob.controller;

import com.starjob.common.Result;
import com.starjob.dto.AnnouncementRequest;
import com.starjob.dto.ReportHandleRequest;
import com.starjob.dto.VerifyRequest;
import com.starjob.entity.Announcement;
import com.starjob.entity.JobReport;
import com.starjob.entity.RiskKeyword;
import com.starjob.entity.SysUser;
import com.starjob.security.SecurityUtil;
import com.starjob.service.ModerationService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 管理员端扩充：数据概览、企业核验、举报处理、安全公告、风险关键词。
 * 路径均在 /admin/** 下，由 Spring Security 强制 ADMIN 角色。
 */
@RestController
@RequestMapping("/admin")
@RequiredArgsConstructor
public class AdminExtController {

    private final ModerationService moderationService;

    // ---------------- 数据概览 + 待办 ----------------

    @GetMapping("/dashboard")
    public Result<Map<String, Object>> dashboard() {
        return Result.success(moderationService.dashboard());
    }

    // ---------------- 企业账号核验 ----------------

    @GetMapping("/enterprises")
    public Result<List<SysUser>> enterprises(@RequestParam(required = false) String status) {
        return Result.success(moderationService.enterprises(status));
    }

    @PostMapping("/enterprise/{id}/verify")
    public Result<Void> verify(@PathVariable Long id, @RequestBody VerifyRequest req) {
        moderationService.verifyEnterprise(id, req, SecurityUtil.currentUserId());
        return Result.success();
    }

    // ---------------- 学生举报处理 ----------------

    @GetMapping("/reports")
    public Result<List<JobReport>> reports(@RequestParam(required = false) String status) {
        return Result.success(moderationService.reports(status));
    }

    @PostMapping("/report/{id}/handle")
    public Result<Void> handleReport(@PathVariable Long id, @RequestBody ReportHandleRequest req) {
        moderationService.handleReport(id, req, SecurityUtil.currentUserId());
        return Result.success();
    }

    // ---------------- 安全公告 ----------------

    @GetMapping("/announcements")
    public Result<List<Announcement>> announcements(@RequestParam(required = false) String status) {
        return Result.success(moderationService.announcements(status));
    }

    @PostMapping("/announcement")
    public Result<Long> addAnnouncement(@RequestBody AnnouncementRequest req) {
        return Result.success(moderationService.saveAnnouncement(req, SecurityUtil.currentUserId()));
    }

    @PutMapping("/announcement/{id}")
    public Result<Void> updateAnnouncement(@PathVariable Long id, @RequestBody AnnouncementRequest req) {
        moderationService.updateAnnouncement(id, req);
        return Result.success();
    }

    @PostMapping("/announcement/{id}/status")
    public Result<Void> announcementStatus(@PathVariable Long id, @RequestParam String status) {
        moderationService.changeAnnouncementStatus(id, status);
        return Result.success();
    }

    @DeleteMapping("/announcement/{id}")
    public Result<Void> deleteAnnouncement(@PathVariable Long id) {
        moderationService.deleteAnnouncement(id);
        return Result.success();
    }

    // ---------------- 风险关键词 ----------------

    @GetMapping("/keywords")
    public Result<List<RiskKeyword>> keywords(@RequestParam(required = false) Integer enabled,
                                              @RequestParam(required = false) String keyword) {
        return Result.success(moderationService.keywords(enabled, keyword));
    }

    @PostMapping("/keyword")
    public Result<Void> addKeyword(@RequestBody RiskKeyword req) {
        moderationService.addKeyword(req);
        return Result.success();
    }

    @PostMapping("/keyword/{id}/toggle")
    public Result<Void> toggleKeyword(@PathVariable Long id) {
        moderationService.toggleKeyword(id);
        return Result.success();
    }

    @DeleteMapping("/keyword/{id}")
    public Result<Void> deleteKeyword(@PathVariable Long id) {
        moderationService.deleteKeyword(id);
        return Result.success();
    }

    // ---------------- 校外岗安心标 / 企业发岗限制 ----------------

    /** 管理员对已上架校外岗授予或撤销资质核验安心标 */
    @PostMapping("/job/{id}/trust")
    public Result<Void> trustBadge(@PathVariable Long id,
                                  @RequestParam(defaultValue = "true") boolean enabled,
                                  @RequestParam(required = false) String remark) {
        moderationService.setTrustBadge(id, enabled, remark, SecurityUtil.currentUserId());
        return Result.success();
    }

    /** 管理员手动解除企业发岗限制 */
    @PostMapping("/enterprise/{id}/unban")
    public Result<Void> unbanEnterprise(@PathVariable Long id) {
        moderationService.unbanEnterprise(id, SecurityUtil.currentUserId());
        return Result.success();
    }
}
