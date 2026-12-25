package com.starjob.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.starjob.common.Constants;
import com.starjob.entity.Job;
import com.starjob.mapper.JobMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 定时任务：把已过报名截止时间、仍为上架中的岗位标记为「已截止」
 */
@Component
@RequiredArgsConstructor
public class JobExpireScheduler {

    private final JobMapper jobMapper;

    /** 每 10 分钟扫描一次 */
    @Scheduled(cron = "0 0/10 * * * ?")
    public void expireJobs() {
        List<Job> expired = jobMapper.selectList(new LambdaQueryWrapper<Job>()
                .eq(Job::getStatus, Constants.JOB_ONLINE)
                .lt(Job::getDeadline, LocalDateTime.now()));
        for (Job job : expired) {
            job.setStatus(Constants.JOB_EXPIRED);
            jobMapper.updateById(job);
        }
    }
}
