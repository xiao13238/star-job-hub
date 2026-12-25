package com.starjob.controller;

import com.starjob.common.Result;
import com.starjob.dto.JobQueryRequest;
import com.starjob.entity.Job;
import com.starjob.security.SecurityUtil;
import com.starjob.service.JobService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 岗位浏览：热门、搜索筛选、详情、智能推荐
 */
@RestController
@RequestMapping("/jobs")
@RequiredArgsConstructor
public class JobController {

    private final JobService jobService;

    /** 热门岗位（Redis 缓存） */
    @GetMapping("/hot")
    public Result<List<Job>> hot() {
        return Result.success(jobService.hotJobs());
    }

    /** 搜索 + 筛选：校内/校外、关键词、地点、薪资、时间 */
    @GetMapping("/search")
    public Result<List<Job>> search(JobQueryRequest query) {
        return Result.success(jobService.search(query));
    }

    /** 岗位详情（Redis 缓存） */
    @GetMapping("/{id}")
    public Result<Job> detail(@PathVariable Long id) {
        return Result.success(jobService.getDetail(id));
    }

    /** 首页推荐：Spring Boot 打分排序 + Dify 生成推荐理由 */
    @GetMapping("/recommend")
    public Result<List<Map<String, Object>>> recommend() {
        Long studentId = SecurityUtil.currentUserId();
        return Result.success(jobService.recommend(studentId));
    }
}
