package com.starjob.match;

import com.starjob.entity.Job;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 单条岗位的匹配结果（分数 + 可读理由）
 */
@Data
public class MatchResult {

    private Job job;

    /** 匹配分（0-100，Spring Boot 计算） */
    private int score;

    /** 匹配理由，如：周末可做、地点在校内、时间不冲突、薪资接近 */
    private List<String> reasons = new ArrayList<>();

    /** 是否进入高优先级推荐（可疑/信息不完整的校外岗位为 false） */
    private boolean highPriority = true;

    public MatchResult(Job job) {
        this.job = job;
    }
}
