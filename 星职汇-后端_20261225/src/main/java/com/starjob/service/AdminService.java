package com.starjob.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.starjob.common.BusinessException;
import com.starjob.entity.Job;
import com.starjob.entity.SysUser;
import com.starjob.mapper.JobMapper;
import com.starjob.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 管理员：用户与异常岗位管理、平台数据查看
 */
@Service
@RequiredArgsConstructor
public class AdminService {

    private final SysUserMapper userMapper;
    private final JobMapper jobMapper;

    public List<SysUser> listUsers(String role) {
        LambdaQueryWrapper<SysUser> q = new LambdaQueryWrapper<>();
        if (role != null && !role.isEmpty()) {
            q.eq(SysUser::getRole, role);
        }
        q.orderByDesc(SysUser::getCreateTime);
        return userMapper.selectList(q);
    }

    public void toggleStatus(Long userId) {
        SysUser user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException("用户不存在");
        }
        user.setStatus("DISABLED".equals(user.getStatus()) ? "ENABLED" : "DISABLED");
        userMapper.updateById(user);
    }

    public List<Job> listSuspiciousJobs() {
        return jobMapper.selectList(new LambdaQueryWrapper<Job>()
                .eq(Job::getSuspicious, 1)
                .orderByDesc(Job::getCreateTime));
    }

    public void forceOffline(Long jobId) {
        Job job = jobMapper.selectById(jobId);
        if (job == null) {
            throw new BusinessException("岗位不存在");
        }
        job.setStatus("OFFLINE");
        jobMapper.updateById(job);
    }
}
