package com.starjob.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.starjob.common.BusinessException;
import com.starjob.common.Constants;
import com.starjob.dto.ReviewRequest;
import com.starjob.entity.Application;
import com.starjob.entity.Job;
import com.starjob.entity.ReviewRecord;
import com.starjob.entity.StudentProfile;
import com.starjob.entity.SysUser;
import com.starjob.mapper.ApplicationMapper;
import com.starjob.mapper.JobMapper;
import com.starjob.mapper.ReviewRecordMapper;
import com.starjob.mapper.StudentProfileMapper;
import com.starjob.mapper.SysUserMapper;
import com.starjob.mq.NoticeEvent;
import com.starjob.mq.NotificationProducer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 报名与审核业务：
 * 报名校验 -> 待审核 -> 通过 / 驳回 / 学生主动取消；审核意见与时间全部落库可查。
 */
@Service
@RequiredArgsConstructor
public class ApplicationService {

    private final ApplicationMapper applicationMapper;
    private final JobMapper jobMapper;
    private final ReviewRecordMapper reviewRecordMapper;
    private final StudentProfileMapper profileMapper;
    private final SysUserMapper sysUserMapper;
    private final NotificationProducer producer;

    // ---------------- 学生报名 ----------------

    @Transactional
    public void apply(Long studentId, Long jobId) {
        Job job = jobMapper.selectById(jobId);
        if (job == null || !Constants.JOB_ONLINE.equals(job.getStatus())) {
            throw new BusinessException("岗位已下架或不存在");
        }
        // 校验1：是否超过报名截止时间
        if (job.getDeadline() != null && job.getDeadline().isBefore(LocalDateTime.now())) {
            throw new BusinessException("该岗位已截止报名");
        }
        // 校验2：是否重复报名
        Long dup = applicationMapper.selectCount(new LambdaQueryWrapper<Application>()
                .eq(Application::getStudentId, studentId)
                .eq(Application::getJobId, jobId));
        if (dup != null && dup > 0) {
            throw new BusinessException("你已报名该岗位，请勿重复报名");
        }
        // 校验3：是否符合基本意向（校内/校外接受度）
        StudentProfile profile = profileMapper.selectOne(
                new LambdaQueryWrapper<StudentProfile>().eq(StudentProfile::getUserId, studentId));
        if (profile != null) {
            if (Constants.TYPE_ON_CAMPUS.equals(job.getJobType())
                    && profile.getAcceptOnCampus() != null && profile.getAcceptOnCampus() == 0) {
                throw new BusinessException("你未选择接受校内兼职，无法报名");
            }
            if (Constants.TYPE_OFF_CAMPUS.equals(job.getJobType())
                    && profile.getAcceptOffCampus() != null && profile.getAcceptOffCampus() == 0) {
                throw new BusinessException("你未选择接受校外兼职，无法报名");
            }
        }

        Application application = new Application();
        application.setStudentId(studentId);
        application.setJobId(jobId);
        application.setEnterpriseUserId(job.getEnterpriseUserId());
        application.setStatus(Constants.APPLY_PENDING);
        application.setApplyTime(LocalDateTime.now());
        application.setUpdateTime(LocalDateTime.now());
        applicationMapper.insert(application);

        // 异步通知学生报名成功
        NoticeEvent event = new NoticeEvent();
        event.setUserId(studentId);
        event.setType(Constants.NOTICE_APPLY_SUCCESS);
        event.setTitle("报名成功");
        event.setContent("你已成功报名「" + job.getTitle() + "」，等待企业审核。");
        event.setRefType("APPLICATION");
        event.setRefId(application.getId());
        producer.sendNotice(event, "notice.apply");
    }

    /** 学生在企业审核前主动取消报名 */
    @Transactional
    public void cancel(Long studentId, Long applicationId) {
        Application application = mustApply(applicationId);
        if (!application.getStudentId().equals(studentId)) {
            throw new BusinessException("不能取消他人的报名");
        }
        if (!Constants.APPLY_PENDING.equals(application.getStatus())) {
            throw new BusinessException("仅待审核状态可取消报名");
        }
        application.setStatus(Constants.APPLY_CANCELED);
        application.setCancelTime(LocalDateTime.now());
        application.setUpdateTime(LocalDateTime.now());
        applicationMapper.updateById(application);
    }

    // ---------------- 企业审核 ----------------

    @Transactional
    public void review(Long enterpriseId, ReviewRequest req) {
        Application application = mustApply(req.getApplicationId());
        Job job = jobMapper.selectById(application.getJobId());
        if (job == null || !job.getEnterpriseUserId().equals(enterpriseId)) {
            throw new BusinessException("无权审核该报名");
        }
        if (!Constants.APPLY_PENDING.equals(application.getStatus())) {
            throw new BusinessException("该报名已处理，不可重复审核");
        }

        boolean approved = Constants.APPLY_APPROVED.equals(req.getResult());
        if (!approved && !StringUtils.hasText(req.getRejectReason())) {
            throw new BusinessException("驳回时必须填写驳回原因");
        }

        LocalDateTime now = LocalDateTime.now();
        if (approved) {
            application.setStatus(Constants.APPLY_APPROVED);
        } else {
            application.setStatus(Constants.APPLY_REJECTED);
            application.setRejectReason(req.getRejectReason());
        }
        application.setReviewTime(now);
        application.setUpdateTime(now);
        applicationMapper.updateById(application);

        // 审核留痕
        ReviewRecord record = new ReviewRecord();
        record.setApplicationId(application.getId());
        record.setReviewerId(enterpriseId);
        record.setResult(req.getResult());
        record.setComment(approved ? req.getComment() : req.getRejectReason());
        record.setCreateTime(now);
        reviewRecordMapper.insert(record);

        // 异步通知学生审核结果，不阻塞审核页面
        NoticeEvent event = new NoticeEvent();
        event.setUserId(application.getStudentId());
        event.setRefType("APPLICATION");
        event.setRefId(application.getId());
        if (approved) {
            event.setType(Constants.NOTICE_APPROVED);
            event.setTitle("审核通过");
            event.setContent("你报名的「" + job.getTitle() + "」已通过审核，请保持联系方式畅通。");
            producer.sendNotice(event, "notice.approved");
        } else {
            event.setType(Constants.NOTICE_REJECTED);
            event.setTitle("审核驳回");
            event.setContent("你报名的「" + job.getTitle() + "」被驳回，原因：" + req.getRejectReason());
            producer.sendNotice(event, "notice.rejected");
        }
    }

    // ---------------- 查询 ----------------

    public List<Application> myApplications(Long studentId, String status) {
        LambdaQueryWrapper<Application> q = new LambdaQueryWrapper<>();
        q.eq(Application::getStudentId, studentId);
        if (StringUtils.hasText(status)) {
            q.eq(Application::getStatus, status);
        }
        q.orderByDesc(Application::getApplyTime);
        List<Application> list = applicationMapper.selectList(q);
        fillJobInfo(list);
        return list;
    }

    public List<Application> enterpriseApplications(Long enterpriseId, String status) {
        // 先查本企业发布的岗位，再查这些岗位下的报名
        List<Long> jobIds = jobMapper.selectList(new LambdaQueryWrapper<Job>()
                        .eq(Job::getEnterpriseUserId, enterpriseId))
                .stream().map(Job::getId).collect(Collectors.toList());
        if (jobIds.isEmpty()) {
            return List.of();
        }
        LambdaQueryWrapper<Application> q = new LambdaQueryWrapper<>();
        q.in(Application::getJobId, jobIds);
        if (StringUtils.hasText(status)) {
            q.eq(Application::getStatus, status);
        }
        q.orderByDesc(Application::getApplyTime);
        List<Application> list = applicationMapper.selectList(q);
        fillJobInfo(list);
        fillStudentInfo(list);
        return list;
    }

    /** 批量填充岗位展示信息，避免逐条查询 */
    private void fillJobInfo(List<Application> list) {
        if (list == null || list.isEmpty()) {
            return;
        }
        List<Long> jobIds = list.stream().map(Application::getJobId).distinct().collect(Collectors.toList());
        Map<Long, Job> jobMap = jobMapper.selectBatchIds(jobIds).stream()
                .collect(Collectors.toMap(Job::getId, Function.identity()));
        for (Application a : list) {
            Job job = jobMap.get(a.getJobId());
            if (job != null) {
                a.setJobTitle(job.getTitle());
                a.setJobType(job.getJobType());
                a.setJobLocation(job.getLocation());
                a.setSalaryMin(job.getSalaryMin());
                a.setSalaryMax(job.getSalaryMax());
            }
        }
    }

    /** 企业端批量填充学生姓名与联系电话 */
    private void fillStudentInfo(List<Application> list) {
        if (list == null || list.isEmpty()) {
            return;
        }
        List<Long> studentIds = list.stream().map(Application::getStudentId).distinct().collect(Collectors.toList());
        Map<Long, SysUser> userMap = sysUserMapper.selectBatchIds(studentIds).stream()
                .collect(Collectors.toMap(SysUser::getId, Function.identity()));
        for (Application a : list) {
            SysUser u = userMap.get(a.getStudentId());
            if (u != null) {
                a.setStudentName(StringUtils.hasText(u.getRealName()) ? u.getRealName() : u.getUsername());
                a.setStudentPhone(u.getPhone());
            }
        }
    }

    private Application mustApply(Long applicationId) {
        Application application = applicationMapper.selectById(applicationId);
        if (application == null) {
            throw new BusinessException("报名记录不存在");
        }
        return application;
    }
}
