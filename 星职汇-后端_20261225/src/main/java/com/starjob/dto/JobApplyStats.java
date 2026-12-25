package com.starjob.dto;

import lombok.Data;

/**
 * 岗位报名统计（按 job_id 分组聚合，非数据库实体）。
 * applyCount = 待审核 + 已通过 + 已驳回，不含学生取消/已过期。
 */
@Data
public class JobApplyStats {

    private Long jobId;

    /** 有效报名人数（不含 CANCELED / EXPIRED） */
    private Integer applyCount;

    /** 待审核人数 */
    private Integer pendingCount;

    /** 已通过（企业录用）人数 */
    private Integer approvedCount;
}
