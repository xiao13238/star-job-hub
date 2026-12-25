package com.starjob.match;

import com.starjob.common.Constants;
import com.starjob.entity.Job;
import com.starjob.entity.StudentProfile;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 智能匹配计算（核心规则全部在 Spring Boot 完成）：
 * 1. 是否接受校内 / 校外；
 * 2. 可工作时间与岗位时间是否冲突；
 * 3. 地点是否接近；
 * 4. 期望薪资与岗位薪资是否接近；
 * 5. 技能与岗位要求是否相关；
 * 6. 岗位有效、未截止、未下架；
 * 7. 校外岗位不因薪资高就无条件前置；信息不完整 / 可疑岗位降低优先级。
 * 注意：本服务只做筛选打分排序，推荐理由文案交给 Dify 生成。
 */
@Service
public class MatchService {

    private static final Set<String> WEEK_TOKENS = Set.of(
            "周一", "周二", "周三", "周四", "周五", "周六", "周日", "周末", "工作日", "白天", "晚间");

    /**
     * 计算单个岗位匹配分；返回 null 表示直接不推荐（类型不接受等硬过滤）
     */
    public MatchResult score(StudentProfile profile, Job job) {
        MatchResult result = new MatchResult(job);

        // 硬条件：岗位必须有效且未截止（调用方也会先过滤，这里再兜底）
        if (!Constants.JOB_ONLINE.equals(job.getStatus())
                || job.getDeadline() == null || job.getDeadline().isBefore(LocalDateTime.now())) {
            return null;
        }

        // 规则1：校内/校外接受度
        if (Constants.TYPE_ON_CAMPUS.equals(job.getJobType())) {
            if (profile.getAcceptOnCampus() != null && profile.getAcceptOnCampus() == 0) {
                return null;
            }
            result.getReasons().add("校内岗位");
        } else {
            if (profile.getAcceptOffCampus() != null && profile.getAcceptOffCampus() == 0) {
                return null;
            }
            result.getReasons().add("校外岗位");
        }

        int score = 60;

        // 规则2：时间是否冲突（关键词粗匹配）
        boolean timeOk = timeCompatible(profile.getAvailableTime(), job.getWorkTime());
        if (timeOk) {
            score += 10;
            result.getReasons().add("时间不冲突");
        }

        // 规则3：地点接近
        if (locationClose(profile.getIntendedLocation(), job.getLocation())) {
            score += 10;
            result.getReasons().add("地点符合意向");
        }

        // 规则4：薪资接近 / 范围有重叠
        if (salaryOverlap(profile, job)) {
            score += 10;
            result.getReasons().add("薪资接近预期");
        }

        // 规则5：技能相关
        if (skillMatch(profile.getSkills(), job.getRequirement(), job.getDescription())) {
            score += 10;
            result.getReasons().add("技能与要求相关");
        }

        // 规则10/11：信息不完整、可疑岗位降低优先级，不进高优先级推荐
        boolean incomplete = isIncomplete(job);
        if (job.getSuspicious() != null && job.getSuspicious() == 1 || incomplete) {
            result.setHighPriority(false);
            score -= 15;
            result.getReasons().add("信息待核实，请先确认对接方真实性");
        }

        result.setScore(Math.max(0, Math.min(100, score)));
        return result;
    }

    private boolean timeCompatible(String studentTime, String jobTime) {
        if (!StringUtils.hasText(studentTime) || !StringUtils.hasText(jobTime)) {
            return true;
        }
        List<String> s = tokens(studentTime);
        List<String> j = tokens(jobTime);
        if (s.isEmpty() || j.isEmpty()) {
            return true;
        }
        // 双方都含具体时段且无交集，视为冲突
        boolean intersect = s.stream().anyMatch(j::contains);
        return intersect || !s.stream().allMatch(t -> WEEK_TOKENS.contains(t));
    }

    private boolean locationClose(String intend, String jobLocation) {
        if (!StringUtils.hasText(intend) || !StringUtils.hasText(jobLocation)) {
            return true;
        }
        return jobLocation.contains(intend) || intend.contains(jobLocation);
    }

    private boolean salaryOverlap(StudentProfile profile, Job job) {
        if (profile.getExpectedSalaryMin() == null || profile.getExpectedSalaryMax() == null
                || job.getSalaryMin() == null || job.getSalaryMax() == null) {
            return true; // 信息不全不扣分
        }
        return job.getSalaryMax() >= profile.getExpectedSalaryMin()
                && job.getSalaryMin() <= profile.getExpectedSalaryMax();
    }

    private boolean skillMatch(String skills, String requirement, String description) {
        if (!StringUtils.hasText(skills)) {
            return false;
        }
        String text = (requirement == null ? "" : requirement) + (description == null ? "" : description);
        return Arrays.stream(skills.split("[,，]"))
                .map(String::trim)
                .filter(StringUtils::hasText)
                .anyMatch(text::contains);
    }

    private boolean isIncomplete(Job job) {
        if (Constants.TYPE_OFF_CAMPUS.equals(job.getJobType())) {
            // 校外岗位缺地点 / 联系方式 / 通勤信息视为信息不完整
            return !StringUtils.hasText(job.getLocation())
                    || !StringUtils.hasText(job.getContact())
                    || job.getTrafficInfo() == null;
        }
        return !StringUtils.hasText(job.getContactDepartment());
    }

    private List<String> tokens(String text) {
        return WEEK_TOKENS.stream().filter(text::contains).collect(Collectors.toList());
    }
}
