package com.starjob.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.starjob.common.BusinessException;
import com.starjob.common.Constants;
import com.starjob.dto.AnnouncementRequest;
import com.starjob.dto.ReportCreateRequest;
import com.starjob.dto.ReportHandleRequest;
import com.starjob.dto.VerifyRequest;
import com.starjob.entity.*;
import com.starjob.mapper.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 管理员端扩充：数据概览、企业核验、举报处理、安全公告、风险关键词。
 * 同时提供学生举报提交与已发布公告查询。
 */
@Service
@RequiredArgsConstructor
public class ModerationService {

    private final SysUserMapper userMapper;
    private final JobMapper jobMapper;
    private final JobReportMapper reportMapper;
    private final AnnouncementMapper announcementMapper;
    private final RiskKeywordMapper keywordMapper;
    private final ApplicationMapper applicationMapper;
    private final JobService jobService;
    private final PublishGuardService publishGuard;
    private final CacheService cacheService;

    // ==================== 数据概览 + 待办 ====================

    public Map<String, Object> dashboard() {
        Map<String, Object> data = new HashMap<>();

        long students = countUser(Constants.ROLE_STUDENT, null);
        long enterprises = countUser(Constants.ROLE_ENTERPRISE, null);
        long pendingEnts = countUser(Constants.ROLE_ENTERPRISE, "PENDING");
        long jobs = jobMapper.selectCount(null);
        long onlineJobs = jobMapper.selectCount(new LambdaQueryWrapper<Job>()
                .eq(Job::getStatus, Constants.JOB_ONLINE));
        long pendingJobs = jobMapper.selectCount(new LambdaQueryWrapper<Job>()
                .eq(Job::getStatus, Constants.JOB_PENDING));
        long pendingReports = reportMapper.selectCount(new LambdaQueryWrapper<JobReport>()
                .eq(JobReport::getStatus, "PENDING"));
        long announcements = announcementMapper.selectCount(null);
        long keywords = keywordMapper.selectCount(new LambdaQueryWrapper<RiskKeyword>()
                .eq(RiskKeyword::getEnabled, 1));

        Map<String, Object> counts = new LinkedHashMap<>();
        counts.put("students", students);
        counts.put("enterprises", enterprises);
        counts.put("jobs", jobs);
        counts.put("onlineJobs", onlineJobs);
        counts.put("pendingJobs", pendingJobs);
        counts.put("pendingEnts", pendingEnts);
        counts.put("pendingReports", pendingReports);
        counts.put("announcements", announcements);
        counts.put("keywords", keywords);
        data.put("counts", counts);
        data.put("distributions", buildDistributions());

        Map<String, Object> todos = new HashMap<>();
        List<Job> pendingJobList = jobService.adminJobs(Constants.JOB_PENDING);
        todos.put("jobs", pendingJobList == null ? Collections.emptyList()
                : pendingJobList.stream().limit(5).collect(Collectors.toList()));
        todos.put("enterprises", userMapper.selectList(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getRole, Constants.ROLE_ENTERPRISE)
                .eq(SysUser::getVerifyStatus, "PENDING")
                .orderByDesc(SysUser::getCreateTime).last("limit 5")));
        todos.put("reports", fillReports(reportMapper.selectList(new LambdaQueryWrapper<JobReport>()
                .eq(JobReport::getStatus, "PENDING")
                .orderByDesc(JobReport::getCreateTime).last("limit 5"))));
        data.put("todos", todos);
        return data;
    }

    private long countUser(String role, String verifyStatus) {
        LambdaQueryWrapper<SysUser> q = new LambdaQueryWrapper<SysUser>().eq(SysUser::getRole, role);
        if (verifyStatus != null) {
            q.eq(SysUser::getVerifyStatus, verifyStatus);
        }
        return userMapper.selectCount(q);
    }

    /**
     * 概览图表所需的状态分布：只 select 分组字段，数据量小，在内存中计数。
     * 缺失的状态由前端按固定顺序补 0，后端只返回实际出现过的 key。
     */
    private Map<String, Map<String, Long>> buildDistributions() {
        Map<String, Map<String, Long>> dist = new LinkedHashMap<>();
        dist.put("jobStatus", groupCount(
                jobMapper.selectList(new LambdaQueryWrapper<Job>().select(Job::getStatus)),
                Job::getStatus));
        dist.put("applyStatus", groupCount(
                applicationMapper.selectList(new LambdaQueryWrapper<Application>().select(Application::getStatus)),
                Application::getStatus));
        dist.put("entVerify", groupCount(
                userMapper.selectList(new LambdaQueryWrapper<SysUser>()
                        .select(SysUser::getVerifyStatus)
                        .eq(SysUser::getRole, Constants.ROLE_ENTERPRISE)),
                SysUser::getVerifyStatus));
        dist.put("reportStatus", groupCount(
                reportMapper.selectList(new LambdaQueryWrapper<JobReport>().select(JobReport::getStatus)),
                JobReport::getStatus));
        dist.put("jobType", groupCount(
                jobMapper.selectList(new LambdaQueryWrapper<Job>().select(Job::getJobType)),
                Job::getJobType));
        return dist;
    }

    private <T> Map<String, Long> groupCount(List<T> list, Function<T, String> keyFn) {
        Map<String, Long> map = new LinkedHashMap<>();
        if (list == null) {
            return map;
        }
        for (T item : list) {
            String key = keyFn.apply(item);
            if (key == null || key.trim().isEmpty()) {
                key = "UNKNOWN";
            }
            map.merge(key, 1L, Long::sum);
        }
        return map;
    }

    // ==================== 企业核验 ====================

    public List<SysUser> enterprises(String verifyStatus) {
        LambdaQueryWrapper<SysUser> q = new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getRole, Constants.ROLE_ENTERPRISE);
        if (verifyStatus != null && !verifyStatus.isEmpty()) {
            q.eq(SysUser::getVerifyStatus, verifyStatus);
        }
        q.orderByDesc(SysUser::getCreateTime);
        List<SysUser> list = userMapper.selectList(q);
        list.forEach(u -> u.setPassword(null));
        return list;
    }

    @Transactional
    public void verifyEnterprise(Long id, VerifyRequest req, Long adminId) {
        SysUser ent = userMapper.selectById(id);
        if (ent == null || !Constants.ROLE_ENTERPRISE.equals(ent.getRole())) {
            throw new BusinessException("企业账号不存在");
        }
        boolean approved = Boolean.TRUE.equals(req.getApproved());
        if (!approved && (req.getRemark() == null || req.getRemark().trim().isEmpty())) {
            throw new BusinessException("驳回时必须填写原因");
        }
        ent.setVerifyStatus(approved ? "APPROVED" : "REJECTED");
        ent.setVerifyRemark(req.getRemark());
        ent.setVerifyTime(LocalDateTime.now());
        ent.setAuditorId(adminId);
        userMapper.updateById(ent);
    }

    /**
     * 校外岗资质核验安心标：仅“校外 + 已上架 + 企业资质已通过”的岗位可授予。
     * 撤销时 enabled=false。
     */
    @Transactional
    public void setTrustBadge(Long jobId, boolean enabled, String remark, Long adminId) {
        Job job = jobMapper.selectById(jobId);
        if (job == null) {
            throw new BusinessException("岗位不存在");
        }
        String note = remark == null ? null : remark.trim();
        if (enabled) {
            if (!Constants.TYPE_OFF_CAMPUS.equals(job.getJobType())) {
                throw new BusinessException("仅校外岗位可授予安心标");
            }
            if (!Constants.JOB_ONLINE.equals(job.getStatus())) {
                throw new BusinessException("岗位审核通过并上架后才能核验授标");
            }
            SysUser ent = job.getEnterpriseUserId() == null ? null
                    : userMapper.selectById(job.getEnterpriseUserId());
            if (ent == null || !"APPROVED".equals(ent.getVerifyStatus())) {
                throw new BusinessException("发布企业资质尚未核验通过，不能授予安心标");
            }
            job.setTrustBadge(1);
            job.setQualRemark((note == null || note.isEmpty()) ? "资质核验通过" : note);
        } else {
            job.setTrustBadge(0);
            job.setQualRemark(note);
        }
        job.setQualTime(LocalDateTime.now());
        job.setQualAuditor(adminId);
        job.setUpdateTime(LocalDateTime.now());
        jobMapper.updateById(job);
        evictJobCache();
    }

    /** 管理员手动解除企业发岗限制。 */
    @Transactional
    public void unbanEnterprise(Long enterpriseId, Long adminId) {
        SysUser ent = userMapper.selectById(enterpriseId);
        if (ent == null || !Constants.ROLE_ENTERPRISE.equals(ent.getRole())) {
            throw new BusinessException("企业账号不存在");
        }
        publishGuard.unban(enterpriseId, adminId, "管理员手动解除");
    }

    // ==================== 举报处理 ====================

    public List<JobReport> reports(String status) {
        LambdaQueryWrapper<JobReport> q = new LambdaQueryWrapper<JobReport>()
                .orderByDesc(JobReport::getCreateTime);
        if (status != null && !status.isEmpty()) {
            q.eq(JobReport::getStatus, status);
        }
        return fillReports(reportMapper.selectList(q));
    }

    @Transactional
    public void handleReport(Long id, ReportHandleRequest req, Long adminId) {
        JobReport report = reportMapper.selectById(id);
        if (report == null) {
            throw new BusinessException("举报记录不存在");
        }
        if (!"PENDING".equals(report.getStatus())) {
            throw new BusinessException("该举报已处理，请勿重复操作");
        }
        String action = "IGNORED".equals(req.getAction()) ? "IGNORED" : "PROCESSED";
        report.setStatus(action);
        report.setHandleRemark(req.getRemark());
        report.setHandlerId(adminId);
        report.setHandleTime(LocalDateTime.now());
        reportMapper.updateById(report);

        Job job = report.getJobId() == null ? null : jobMapper.selectById(report.getJobId());

        // 可选：下架被举报岗位（忽略时管理员也可手动勾选下架）
        if (Boolean.TRUE.equals(req.getOfflineJob()) && job != null
                && !Constants.JOB_OFFLINE.equals(job.getStatus())) {
            job.setStatus(Constants.JOB_OFFLINE);
            job.setUpdateTime(LocalDateTime.now());
            jobMapper.updateById(job);
            evictJobCache();
        }

        // 仅“已处理（举报核实）”累计企业违规，并按严重程度/累计次数自动或手动限制发岗
        if ("PROCESSED".equals(action) && job != null && job.getEnterpriseUserId() != null) {
            SysUser ent = userMapper.selectById(job.getEnterpriseUserId());
            if (ent != null && Constants.ROLE_ENTERPRISE.equals(ent.getRole())) {
                int count = (ent.getViolationCount() == null ? 0 : ent.getViolationCount()) + 1;
                ent.setViolationCount(count);
                ent.setLastViolationTime(LocalDateTime.now());
                userMapper.updateById(ent);

                String reasonType = report.getReasonType() == null ? "" : report.getReasonType();
                boolean severe = reasonType.contains("诈骗") || reasonType.contains("刷单")
                        || reasonType.contains("证件") || reasonType.contains("收费");
                boolean manualBan = Boolean.TRUE.equals(req.getBanPublish());
                boolean autoBan = severe || count >= 3;

                Integer banDays = null;
                if (manualBan) {
                    // 管理员显式勾选：优先使用所选天数（0=永久），未选则按严重程度给默认值
                    banDays = req.getBanDays() != null ? req.getBanDays() : (severe ? 30 : 7);
                } else if (autoBan) {
                    // 严重违规或累计 3 次：系统自动限制，无需管理员额外勾选
                    banDays = severe ? 30 : 7;
                }

                if (banDays != null) {
                    String reason = "举报核实违规（" + reasonType + "），累计 " + count + " 次";
                    publishGuard.applyBan(ent.getId(), reason, banDays);
                }
            }
        }
    }

    /** 岗位/企业状态变更后清理岗位相关缓存，避免详情与列表仍展示旧状态 */
    private void evictJobCache() {
        cacheService.deleteByPrefix(Constants.CACHE_JOB_DETAIL);
        cacheService.delete(Constants.CACHE_HOT_JOBS);
        cacheService.deleteByPrefix(Constants.CACHE_RECOMMEND);
    }

    @Transactional
    public void createReport(Long studentId, ReportCreateRequest req) {
        if (req.getJobId() == null) {
            throw new BusinessException("缺少被举报岗位");
        }
        Job job = jobMapper.selectById(req.getJobId());
        if (job == null) {
            throw new BusinessException("岗位不存在");
        }
        if (req.getReasonType() == null || req.getReasonType().trim().isEmpty()) {
            throw new BusinessException("请选择举报类型");
        }
        Long dup = reportMapper.selectCount(new LambdaQueryWrapper<JobReport>()
                .eq(JobReport::getJobId, req.getJobId())
                .eq(JobReport::getReporterId, studentId)
                .eq(JobReport::getStatus, "PENDING"));
        if (dup != null && dup > 0) {
            throw new BusinessException("你已举报过该岗位，正在处理中");
        }
        JobReport r = new JobReport();
        r.setJobId(req.getJobId());
        r.setReporterId(studentId);
        r.setReasonType(req.getReasonType());
        r.setDetail(req.getDetail());
        r.setStatus("PENDING");
        r.setCreateTime(LocalDateTime.now());
        reportMapper.insert(r);
    }

    private List<JobReport> fillReports(List<JobReport> list) {
        if (list == null || list.isEmpty()) {
            return list;
        }
        Set<Long> jobIds = list.stream().map(JobReport::getJobId).filter(Objects::nonNull).collect(Collectors.toSet());
        Set<Long> userIds = list.stream().map(JobReport::getReporterId).filter(Objects::nonNull).collect(Collectors.toSet());

        Map<Long, String> jobTitles = jobIds.isEmpty() ? Collections.emptyMap()
                : jobMapper.selectBatchIds(jobIds).stream()
                .collect(Collectors.toMap(Job::getId, Job::getTitle, (a, b) -> a));
        Map<Long, String> userNames = userIds.isEmpty() ? Collections.emptyMap()
                : userMapper.selectBatchIds(userIds).stream()
                .collect(Collectors.toMap(SysUser::getId,
                        u -> u.getRealName() != null ? u.getRealName() : u.getUsername(), (a, b) -> a));

        list.forEach(r -> {
            r.setJobTitle(jobTitles.get(r.getJobId()));
            r.setReporterName(userNames.get(r.getReporterId()));
        });
        return list;
    }

    // ==================== 安全公告 ====================

    public List<Announcement> announcements(String status) {
        LambdaQueryWrapper<Announcement> q = new LambdaQueryWrapper<Announcement>()
                .orderByDesc(Announcement::getCreateTime);
        if (status != null && !status.isEmpty()) {
            q.eq(Announcement::getStatus, status);
        }
        return announcementMapper.selectList(q);
    }

    public List<Announcement> publishedAnnouncements() {
        return announcementMapper.selectList(new LambdaQueryWrapper<Announcement>()
                .eq(Announcement::getStatus, "PUBLISHED")
                .orderByDesc(Announcement::getCreateTime));
    }

    @Transactional
    public Long saveAnnouncement(AnnouncementRequest req, Long adminId) {
        if (req.getTitle() == null || req.getTitle().trim().isEmpty()) {
            throw new BusinessException("公告标题不能为空");
        }
        if (req.getContent() == null || req.getContent().trim().isEmpty()) {
            throw new BusinessException("公告内容不能为空");
        }
        Announcement a = new Announcement();
        a.setTitle(req.getTitle().trim());
        a.setContent(req.getContent().trim());
        a.setStatus("OFFLINE".equals(req.getStatus()) ? "OFFLINE" : "PUBLISHED");
        a.setPublisherId(adminId);
        a.setCreateTime(LocalDateTime.now());
        a.setUpdateTime(LocalDateTime.now());
        announcementMapper.insert(a);
        return a.getId();
    }

    @Transactional
    public void updateAnnouncement(Long id, AnnouncementRequest req) {
        Announcement a = announcementMapper.selectById(id);
        if (a == null) {
            throw new BusinessException("公告不存在");
        }
        if (req.getTitle() != null && !req.getTitle().trim().isEmpty()) {
            a.setTitle(req.getTitle().trim());
        }
        if (req.getContent() != null && !req.getContent().trim().isEmpty()) {
            a.setContent(req.getContent().trim());
        }
        if (req.getStatus() != null && !req.getStatus().isEmpty()) {
            a.setStatus("OFFLINE".equals(req.getStatus()) ? "OFFLINE" : "PUBLISHED");
        }
        a.setUpdateTime(LocalDateTime.now());
        announcementMapper.updateById(a);
    }

    public void changeAnnouncementStatus(Long id, String status) {
        Announcement a = announcementMapper.selectById(id);
        if (a == null) {
            throw new BusinessException("公告不存在");
        }
        a.setStatus("OFFLINE".equals(status) ? "OFFLINE" : "PUBLISHED");
        a.setUpdateTime(LocalDateTime.now());
        announcementMapper.updateById(a);
    }

    public void deleteAnnouncement(Long id) {
        announcementMapper.deleteById(id);
    }

    // ==================== 风险关键词 ====================

    public List<RiskKeyword> keywords(Integer enabled, String keyword) {
        LambdaQueryWrapper<RiskKeyword> q = new LambdaQueryWrapper<RiskKeyword>()
                .orderByDesc(RiskKeyword::getEnabled)
                .orderByDesc(RiskKeyword::getCreateTime);
        if (enabled != null) {
            q.eq(RiskKeyword::getEnabled, enabled);
        }
        if (keyword != null && !keyword.trim().isEmpty()) {
            q.like(RiskKeyword::getWord, keyword.trim());
        }
        return keywordMapper.selectList(q);
    }

    @Transactional
    public void addKeyword(RiskKeyword req) {
        if (req.getWord() == null || req.getWord().trim().isEmpty()) {
            throw new BusinessException("关键词不能为空");
        }
        String word = req.getWord().trim();
        Long dup = keywordMapper.selectCount(new LambdaQueryWrapper<RiskKeyword>()
                .eq(RiskKeyword::getWord, word));
        if (dup != null && dup > 0) {
            throw new BusinessException("关键词已存在");
        }
        RiskKeyword k = new RiskKeyword();
        k.setWord(word);
        k.setCategory(req.getCategory() == null || req.getCategory().trim().isEmpty()
                ? "综合风险" : req.getCategory().trim());
        k.setEnabled(req.getEnabled() == null ? 1 : req.getEnabled());
        k.setCreateTime(LocalDateTime.now());
        keywordMapper.insert(k);
        cacheService.delete(Constants.CACHE_RISK_WORDS);
    }

    public void toggleKeyword(Long id) {
        RiskKeyword k = keywordMapper.selectById(id);
        if (k == null) {
            throw new BusinessException("关键词不存在");
        }
        k.setEnabled(k.getEnabled() != null && k.getEnabled() == 1 ? 0 : 1);
        keywordMapper.updateById(k);
        cacheService.delete(Constants.CACHE_RISK_WORDS);
    }

    public void deleteKeyword(Long id) {
        keywordMapper.deleteById(id);
        cacheService.delete(Constants.CACHE_RISK_WORDS);
    }
}
