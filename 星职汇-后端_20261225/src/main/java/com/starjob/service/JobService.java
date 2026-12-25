package com.starjob.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.starjob.client.DifyClient;
import com.starjob.common.BusinessException;
import com.starjob.common.Constants;
import com.starjob.dto.JobApplyStats;
import com.starjob.dto.JobQueryRequest;
import com.starjob.dto.JobSaveRequest;
import com.starjob.entity.Application;
import com.starjob.entity.Job;
import com.starjob.entity.StudentProfile;
import com.starjob.entity.SysUser;
import com.starjob.mapper.ApplicationMapper;
import com.starjob.mapper.JobMapper;
import com.starjob.mapper.StudentProfileMapper;
import com.starjob.match.MatchResult;
import com.starjob.match.MatchService;
import com.starjob.mq.NoticeEvent;
import com.starjob.mq.NotificationProducer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 岗位业务：发布、编辑、下架、详情、搜索筛选、热门岗位、智能推荐
 */
@Service
@RequiredArgsConstructor
public class JobService {

    private final JobMapper jobMapper;
    private final StudentProfileMapper profileMapper;
    private final ApplicationMapper applicationMapper;
    private final com.starjob.mapper.SysUserMapper sysUserMapper;
    private final CacheService cacheService;
    private final MatchService matchService;
    private final DifyClient difyClient;
    private final NotificationProducer producer;
    private final RiskScanService riskScanService;
    private final PublishGuardService publishGuard;

    private static final long DETAIL_EXPIRE = 300;     // 详情缓存 5 分钟
    private static final long HOT_EXPIRE = 300;        // 热门缓存 5 分钟
    private static final long RECOMMEND_EXPIRE = 600;  // 推荐缓存 10 分钟
    private static final int RANK_RECALL_SIZE = 20;    // 规则召回后交给智能体重排的候选数
    private static final int RECOMMEND_RETURN_SIZE = 10;
    private static final int JOB_TEXT_LIMIT = 160;
    private static final ObjectMapper JSON = new ObjectMapper();

    // ---------------- 企业发布 / 编辑 / 下架 ----------------

    @Transactional
    public Long publish(Long enterpriseId, JobSaveRequest req) {
        // 被限制发岗的企业直接拦截，原因由全局异常处理返回前端
        publishGuard.checkCanPublish(enterpriseId);
        Job job = buildJob(req);
        job.setEnterpriseUserId(enterpriseId);
        // 先审后发：企业新发布岗位进入待审核，管理员通过后才上架
        job.setStatus(Constants.JOB_PENDING);
        job.setAuditRemark(null);
        job.setAuditTime(null);
        job.setAuditorId(null);
        job.setViewCount(0);
        job.setSuspicious(0);
        markSuspicious(job);
        applyRiskScan(job);
        job.setCreateTime(LocalDateTime.now());
        job.setUpdateTime(LocalDateTime.now());
        jobMapper.insert(job);
        evictJobCache();
        return job.getId();
    }

    @Transactional
    public void update(Long enterpriseId, JobSaveRequest req) {
        publishGuard.checkCanPublish(enterpriseId);
        Job job = mustOwnJob(req.getId(), enterpriseId);
        applySave(req, job);
        markSuspicious(job);
        applyRiskScan(job);
        // 企业修改内容后重新进入待审核，并清空上一次审核意见
        job.setStatus(Constants.JOB_PENDING);
        job.setAuditRemark(null);
        job.setAuditTime(null);
        job.setAuditorId(null);
        job.setUpdateTime(LocalDateTime.now());
        jobMapper.updateById(job);
        evictJobCache();
    }

    @Transactional
    public void offline(Long enterpriseId, Long jobId) {
        Job job = mustOwnJob(jobId, enterpriseId);
        job.setStatus(Constants.JOB_OFFLINE);
        job.setUpdateTime(LocalDateTime.now());
        jobMapper.updateById(job);
        evictJobCache();

        // 异步通知已报名该岗位的学生：岗位已下架
        List<Application> applicants = applicationMapper.selectList(
                new LambdaQueryWrapper<Application>().eq(Application::getJobId, jobId));
        for (Application app : applicants) {
            NoticeEvent event = new NoticeEvent();
            event.setUserId(app.getStudentId());
            event.setType(Constants.NOTICE_JOB_OFFLINE);
            event.setTitle("岗位已下架");
            event.setContent("你报名的「" + job.getTitle() + "」已被企业下架，请关注其他岗位。");
            event.setRefType("JOB");
            event.setRefId(jobId);
            producer.sendNotice(event, "notice.offline");
        }
    }

    /** 企业查看自己发布的全部岗位（含待审核/已驳回/已下架/已截止），带报名/待审/录用计数 */
    public List<Job> myJobs(Long enterpriseId) {
        List<Job> jobs = jobMapper.selectList(new LambdaQueryWrapper<Job>()
                .eq(Job::getEnterpriseUserId, enterpriseId)
                .orderByDesc(Job::getCreateTime));
        fillApplyStats(jobs);
        return jobs;
    }

    // ---------------- 管理员岗位审核 ----------------

    /** 管理员按状态查看岗位：PENDING 待审核 / ONLINE 已通过 / REJECTED 已驳回，空或 ALL 为全部 */
    public List<Job> adminJobs(String status) {
        LambdaQueryWrapper<Job> w = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(status) && !"ALL".equalsIgnoreCase(status)) {
            w.eq(Job::getStatus, status);
        }
        w.orderByDesc(Job::getUpdateTime).orderByDesc(Job::getCreateTime);
        List<Job> jobs = jobMapper.selectList(w);
        if (!jobs.isEmpty()) {
            Set<Long> userIds = jobs.stream().map(Job::getEnterpriseUserId).collect(Collectors.toSet());
            Map<Long, String> nameMap = sysUserMapper.selectBatchIds(userIds).stream()
                    .collect(Collectors.toMap(
                            com.starjob.entity.SysUser::getId,
                            u -> StringUtils.hasText(u.getEnterpriseName())
                                    ? u.getEnterpriseName()
                                    : (StringUtils.hasText(u.getRealName()) ? u.getRealName() : u.getUsername()),
                            (a, b) -> a));
            jobs.forEach(j -> j.setEnterpriseName(nameMap.get(j.getEnterpriseUserId())));
        }
        return jobs;
    }

    /** 管理员审核岗位：通过则上架，驳回必须填写原因，并异步通知发布企业 */
    @Transactional
    public void audit(Long jobId, boolean approved, String remark, Long adminId) {
        Job job = jobMapper.selectById(jobId);
        if (job == null) {
            throw new BusinessException("岗位不存在");
        }
        if (!Constants.JOB_PENDING.equals(job.getStatus())) {
            throw new BusinessException("该岗位当前不在待审核状态");
        }
        String note = remark == null ? "" : remark.trim();
        if (!approved && !StringUtils.hasText(note)) {
            throw new BusinessException("驳回必须填写原因");
        }

        job.setAuditorId(adminId);
        job.setAuditTime(LocalDateTime.now());
        if (approved) {
            job.setStatus(Constants.JOB_ONLINE);
            job.setAuditRemark(StringUtils.hasText(note) ? note : "审核通过");
        } else {
            job.setStatus(Constants.JOB_REJECTED);
            job.setAuditRemark(note);
        }
        job.setUpdateTime(LocalDateTime.now());
        jobMapper.updateById(job);
        evictJobCache();

        NoticeEvent event = new NoticeEvent();
        event.setUserId(job.getEnterpriseUserId());
        event.setRefType("JOB");
        event.setRefId(jobId);
        if (approved) {
            event.setType(Constants.NOTICE_JOB_APPROVED);
            event.setTitle("岗位审核通过");
            event.setContent("你发布的「" + job.getTitle() + "」已通过审核并上架展示。");
        } else {
            event.setType(Constants.NOTICE_JOB_REJECTED);
            event.setTitle("岗位审核未通过");
            event.setContent("你发布的「" + job.getTitle() + "」未通过审核，原因：" + note + "。修改后可重新提交审核。");
        }
        producer.sendNotice(event, "notice.audit");
    }

    // ---------------- 学生浏览 / 搜索 ----------------

    public Job getDetail(Long jobId) {
        Job job = jobMapper.selectById(jobId);
        if (job == null || (job.getDeleted() != null && job.getDeleted() == 1)) {
            throw new BusinessException("岗位不存在或已删除");
        }
        // 未上架岗位仅发布企业本人和管理员可见，且不计浏览量、不写对外缓存
        if (!Constants.JOB_ONLINE.equals(job.getStatus())) {
            Long currentId = com.starjob.security.SecurityUtil.currentUserId();
            String role = com.starjob.security.SecurityUtil.currentRole();
            boolean owner = currentId.equals(job.getEnterpriseUserId());
            boolean admin = Constants.ROLE_ADMIN.equals(role);
            boolean applied = false;
            if (!owner && !admin) {
                // 已报名该岗位的学生允许只读回看（岗位可能已下架/截止）；
                // 报名按钮在前端按状态禁用，后端 apply 也只接受 ONLINE 岗位，不会产生新报名。
                Long mine = applicationMapper.selectCount(new LambdaQueryWrapper<Application>()
                        .eq(Application::getJobId, jobId)
                        .eq(Application::getStudentId, currentId));
                applied = mine != null && mine > 0;
            }
            if (!owner && !admin && !applied) {
                throw new BusinessException("岗位不存在或未上架");
            }
            // 企业预览、管理员审核或学生回看时，都实时带上企业信息与报名计数
            enrichStudentJobs(List.of(job));
            return job;
        }
        String key = Constants.CACHE_JOB_DETAIL + jobId;
        Object cached = cacheService.get(key);
        if (cached instanceof Job) {
            Job hit = (Job) cached;
            // 报名统计与企业信任信息实时填充，不写入详情缓存，避免审核后数字滞后
            enrichStudentJobs(List.of(hit));
            return hit;
        }
        // 浏览量 +1
        job.setViewCount(job.getViewCount() == null ? 1 : job.getViewCount() + 1);
        jobMapper.updateById(job);
        cacheService.set(key, job, DETAIL_EXPIRE);
        enrichStudentJobs(List.of(job));
        return job;
    }

    public List<Job> search(JobQueryRequest query) {
        LambdaQueryWrapper<Job> q = buildSearchWrapper(query);
        q.orderByDesc(Job::getCreateTime);
        List<Job> jobs = jobMapper.selectList(q);
        enrichStudentJobs(jobs);
        return jobs;
    }

    @SuppressWarnings("unchecked")
    public List<Job> hotJobs() {
        Object cached = cacheService.get(Constants.CACHE_HOT_JOBS);
        List<Job> hot;
        if (cached instanceof List) {
            hot = (List<Job>) cached;
        } else {
            LambdaQueryWrapper<Job> q = new LambdaQueryWrapper<>();
            q.eq(Job::getStatus, Constants.JOB_ONLINE)
                    .ge(Job::getDeadline, LocalDateTime.now())
                    .orderByDesc(Job::getViewCount)
                    .last("limit 10");
            hot = jobMapper.selectList(q);
            // 先缓存不含实时统计的岗位主体，返回前再填充，避免报名计数被热点缓存固定
            cacheService.set(Constants.CACHE_HOT_JOBS, hot, HOT_EXPIRE);
        }
        enrichStudentJobs(hot);
        return hot;
    }

    // ---------------- 智能推荐（Spring Boot 打分排序，Dify 只生成理由） ----------------

    public List<Map<String, Object>> recommend(Long studentId) {
        String key = Constants.CACHE_RECOMMEND + studentId;
        Object cached = cacheService.get(key);
        if (cached instanceof List) {
            return (List<Map<String, Object>>) cached;
        }

        StudentProfile profile = profileMapper.selectOne(
                new LambdaQueryWrapper<StudentProfile>().eq(StudentProfile::getUserId, studentId));
        if (profile == null) {
            return new ArrayList<>();
        }

        // 已报名的岗位不再推荐
        Set<Long> appliedJobIds = applicationMapper.selectList(
                        new LambdaQueryWrapper<Application>().eq(Application::getStudentId, studentId))
                .stream().map(Application::getJobId).collect(Collectors.toSet());

        List<Job> candidates = jobMapper.selectList(new LambdaQueryWrapper<Job>()
                .eq(Job::getStatus, Constants.JOB_ONLINE)
                .ge(Job::getDeadline, LocalDateTime.now()));

        // 第一步：规则引擎硬过滤 + 打分排序，召回前 RANK_RECALL_SIZE 个候选岗位
        List<MatchResult> ranked = candidates.stream()
                .filter(j -> !appliedJobIds.contains(j.getId()))
                .map(j -> matchService.score(profile, j))
                .filter(r -> r != null)
                .sorted(Comparator
                        .comparingInt(MatchResult::getScore).reversed()
                        .thenComparing(r -> !r.isHighPriority()))
                .limit(RANK_RECALL_SIZE)
                .collect(Collectors.toList());

        if (ranked.isEmpty()) {
            cacheService.set(key, new ArrayList<>(), RECOMMEND_EXPIRE);
            return new ArrayList<>();
        }

        // 第二步：把学生画像和候选岗位一次性交给 Dify 智能体，在白名单内语义精选/重排并写理由。
        // 未配置 Key、超时或返回非法时 picks 为 null，自动降级为规则顺序。
        String studentSummary = buildStudentSummary(profile);
        String jobsJson = buildRankJobsJson(ranked);
        List<DifyClient.AiPick> picks = difyClient.recommendRank(studentSummary, jobsJson);

        Map<Long, MatchResult> byId = ranked.stream()
                .collect(Collectors.toMap(r -> r.getJob().getId(), r -> r, (a, b) -> a));
        Map<Long, String> aiReason = new HashMap<>();
        List<MatchResult> ordered = new ArrayList<>();
        Set<Long> usedIds = new HashSet<>();

        if (picks != null) {
            for (DifyClient.AiPick pick : picks) {
                MatchResult mr = byId.get(pick.jobId);
                // 只接受规则召回范围内、未重复的岗位 ID，防止模型幻觉出不存在/不可报的岗位
                if (mr == null || !usedIds.add(pick.jobId)) {
                    continue;
                }
                ordered.add(mr);
                if (StringUtils.hasText(pick.reason)) {
                    aiReason.put(pick.jobId, clipText(pick.reason, 300));
                }
                if (ordered.size() >= RECOMMEND_RETURN_SIZE) {
                    break;
                }
            }
        }

        // 第三步：AI 未覆盖的名额用规则排序结果补齐，保证始终有稳定推荐
        for (MatchResult mr : ranked) {
            if (ordered.size() >= RECOMMEND_RETURN_SIZE) {
                break;
            }
            if (usedIds.add(mr.getJob().getId())) {
                ordered.add(mr);
            }
        }

        // 推荐卡片同样带出报名热度与企业信任信息（随推荐结果缓存，计数最多滞后推荐缓存周期）
        enrichStudentJobs(ordered.stream()
                .map(MatchResult::getJob)
                .collect(Collectors.toList()));

        List<Map<String, Object>> result = new ArrayList<>();
        for (MatchResult mr : ordered) {
            Long jobId = mr.getJob().getId();
            Map<String, Object> item = new HashMap<>();
            item.put("job", mr.getJob());
            item.put("score", mr.getScore());
            item.put("reasons", mr.getReasons());
            item.put("highPriority", mr.isHighPriority());
            // 仅 AI 选中并给出理由的岗位有 difyReason；其余岗位前端展示规则标签
            item.put("difyReason", aiReason.get(jobId));
            item.put("rankedByAi", aiReason.containsKey(jobId));
            result.add(item);
        }

        cacheService.set(key, result, RECOMMEND_EXPIRE);
        return result;
    }

    // ---------------- 报名统计与企业信任信息填充 ----------------

    /** 批量填充岗位报名计数；没有任何报名记录的岗位补 0，避免前端出现 null */
    private void fillApplyStats(List<Job> jobs) {
        if (jobs == null || jobs.isEmpty()) {
            return;
        }
        List<Long> jobIds = jobs.stream().map(Job::getId).collect(Collectors.toList());
        Map<Long, JobApplyStats> statMap = new HashMap<>();
        for (JobApplyStats s : applicationMapper.countStatsByJobIds(jobIds)) {
            if (s != null && s.getJobId() != null) {
                statMap.put(s.getJobId(), s);
            }
        }
        for (Job j : jobs) {
            JobApplyStats s = statMap.get(j.getId());
            j.setApplyCount(s == null ? 0 : nzInt(s.getApplyCount()));
            j.setPendingCount(s == null ? 0 : nzInt(s.getPendingCount()));
            j.setApprovedCount(s == null ? 0 : nzInt(s.getApprovedCount()));
        }
    }

    /** 学生端批量填充企业名称、核验状态与累计违规次数，用于构建双向信任展示 */
    private void fillEnterpriseTrust(List<Job> jobs) {
        if (jobs == null || jobs.isEmpty()) {
            return;
        }
        Set<Long> userIds = jobs.stream().map(Job::getEnterpriseUserId).collect(Collectors.toSet());
        Map<Long, SysUser> userMap = sysUserMapper.selectBatchIds(userIds).stream()
                .collect(Collectors.toMap(SysUser::getId, u -> u, (a, b) -> a));
        for (Job j : jobs) {
            SysUser u = userMap.get(j.getEnterpriseUserId());
            if (u == null) {
                continue;
            }
            if (!StringUtils.hasText(j.getEnterpriseName())) {
                j.setEnterpriseName(StringUtils.hasText(u.getEnterpriseName())
                        ? u.getEnterpriseName()
                        : (StringUtils.hasText(u.getRealName()) ? u.getRealName() : u.getUsername()));
            }
            j.setEnterpriseVerifyStatus(u.getVerifyStatus());
            j.setEnterpriseViolationCount(u.getViolationCount() == null ? 0 : u.getViolationCount());
        }
    }

    /** 学生侧岗位列表/详情统一填充：企业信任信息 + 报名统计 */
    private void enrichStudentJobs(List<Job> jobs) {
        fillEnterpriseTrust(jobs);
        fillApplyStats(jobs);
    }

    private int nzInt(Integer value) {
        return value == null ? 0 : value;
    }

    // ---------------- 内部方法 ----------------

    private Job mustOwnJob(Long jobId, Long enterpriseId) {
        Job job = jobMapper.selectById(jobId);
        if (job == null) {
            throw new BusinessException("岗位不存在");
        }
        if (!job.getEnterpriseUserId().equals(enterpriseId)) {
            throw new BusinessException("只能操作自己发布的岗位");
        }
        return job;
    }

    private Job buildJob(JobSaveRequest req) {
        Job job = new Job();
        applySave(req, job);
        return job;
    }

    private void applySave(JobSaveRequest req, Job job) {
        job.setTitle(req.getTitle());
        job.setJobType(req.getJobType());
        job.setLocation(req.getLocation());
        job.setCampusArea(req.getCampusArea());
        job.setContactDepartment(req.getContactDepartment());
        job.setWorkTime(req.getWorkTime());
        job.setCommuteDistance(req.getCommuteDistance());
        job.setNeedOut(req.getNeedOut());
        job.setTrafficInfo(req.getTrafficInfo());
        job.setSalaryMin(req.getSalaryMin());
        job.setSalaryMax(req.getSalaryMax());
        job.setRequirement(req.getRequirement());
        job.setDescription(req.getDescription());
        job.setDeadline(req.getDeadline());
        job.setContact(req.getContact());
        job.setQualMaterial(req.getQualMaterial());
    }

    /** 用启用中的风险词扫描岗位文本，命中高风险分类时同步置可疑标记（不改变待审核状态机） */
    private void applyRiskScan(Job job) {
        RiskScanService.ScanResult scan = riskScanService.scan(
                job.getTitle(), job.getDescription(), job.getRequirement());
        List<String> hits = scan.getWords();
        job.setRiskHits(hits == null || hits.isEmpty() ? null : String.join(",", hits));
        job.setRiskLevel(scan.getLevel());
        if ("HIGH".equals(scan.getLevel())) {
            job.setSuspicious(1);
        }
    }

    /** 校外岗位缺对接/交通信息，或校内缺对接部门时标记可疑，降低推荐优先级 */
    private void markSuspicious(Job job) {
        boolean incomplete;
        if (Constants.TYPE_OFF_CAMPUS.equals(job.getJobType())) {
            incomplete = !StringUtils.hasText(job.getLocation())
                    || !StringUtils.hasText(job.getContact())
                    || job.getTrafficInfo() == null;
        } else {
            incomplete = !StringUtils.hasText(job.getContactDepartment());
        }
        job.setSuspicious(incomplete ? 1 : 0);
    }

    private LambdaQueryWrapper<Job> buildSearchWrapper(JobQueryRequest q) {
        LambdaQueryWrapper<Job> w = new LambdaQueryWrapper<>();
        w.eq(Job::getStatus, Constants.JOB_ONLINE)
                .ge(Job::getDeadline, LocalDateTime.now());
        if (StringUtils.hasText(q.getJobType()) && !"ALL".equalsIgnoreCase(q.getJobType())) {
            w.eq(Job::getJobType, q.getJobType());
        }
        if (StringUtils.hasText(q.getKeyword())) {
            w.and(wd -> wd.like(Job::getTitle, q.getKeyword())
                    .or().like(Job::getRequirement, q.getKeyword()));
        }
        if (StringUtils.hasText(q.getLocation())) {
            w.like(Job::getLocation, q.getLocation());
        }
        if (q.getSalaryMin() != null) {
            w.ge(Job::getSalaryMax, q.getSalaryMin());
        }
        if (q.getSalaryMax() != null) {
            w.le(Job::getSalaryMin, q.getSalaryMax());
        }
        if (StringUtils.hasText(q.getWorkTime())) {
            w.like(Job::getWorkTime, q.getWorkTime());
        }
        return w;
    }

    private void evictJobCache() {
        cacheService.deleteByPrefix(Constants.CACHE_JOB_DETAIL);
        cacheService.delete(Constants.CACHE_HOT_JOBS);
        cacheService.deleteByPrefix(Constants.CACHE_RECOMMEND);
    }

    private String buildStudentSummary(StudentProfile p) {
        StringBuilder sb = new StringBuilder();
        sb.append("可工作时间：").append(nz(p.getAvailableTime()));
        sb.append("；期望薪资：");
        if (p.getExpectedSalaryMin() == null || p.getExpectedSalaryMax() == null) {
            sb.append("未填写");
        } else {
            sb.append(p.getExpectedSalaryMin()).append('-').append(p.getExpectedSalaryMax()).append("元/时");
        }
        sb.append("；技能：").append(nz(p.getSkills()));
        sb.append("；意向地点：").append(nz(p.getIntendedLocation()));
        sb.append("；接受校内岗位：").append(yesNo(p.getAcceptOnCampus()));
        sb.append("；接受校外岗位：").append(yesNo(p.getAcceptOffCampus()));
        if (StringUtils.hasText(p.getIntro())) {
            sb.append("；自我介绍：").append(clipText(p.getIntro(), 200));
        }
        return sb.toString();
    }

    /** 传给推荐智能体的候选岗位精简 JSON（只保留匹配所需字段并截断长文本，控制 token） */
    private String buildRankJobsJson(List<MatchResult> ranked) {
        List<Map<String, Object>> brief = new ArrayList<>();
        for (MatchResult mr : ranked) {
            Job j = mr.getJob();
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", j.getId());
            m.put("title", j.getTitle());
            m.put("jobType", j.getJobType());
            m.put("location", j.getLocation());
            m.put("workTime", j.getWorkTime());
            m.put("salaryMin", j.getSalaryMin());
            m.put("salaryMax", j.getSalaryMax());
            m.put("requirement", clipText(j.getRequirement(), JOB_TEXT_LIMIT));
            m.put("description", clipText(j.getDescription(), JOB_TEXT_LIMIT));
            m.put("ruleScore", mr.getScore());
            m.put("ruleReasons", mr.getReasons());
            brief.add(m);
        }
        try {
            return JSON.writeValueAsString(brief);
        } catch (Exception e) {
            return "[]";
        }
    }

    private String clipText(String text, int max) {
        if (text == null) {
            return "";
        }
        String t = text.trim().replaceAll("\\s+", " ");
        return t.length() > max ? t.substring(0, max) + "…" : t;
    }

    private String nz(String text) {
        return StringUtils.hasText(text) ? text.trim() : "未填写";
    }

    private String yesNo(Integer flag) {
        if (flag == null) {
            return "未设置";
        }
        return flag == 1 ? "是" : "否";
    }

    private String buildJobSummary(Job j) {
        return "岗位：" + j.getTitle() + "；类型：" + j.getJobType()
                + "；地点：" + j.getLocation() + "；时间：" + j.getWorkTime()
                + "；薪资：" + j.getSalaryMin() + "-" + j.getSalaryMax();
    }
}
