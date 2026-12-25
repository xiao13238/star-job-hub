package com.starjob.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 学生举报记录
 * status：PENDING-待处理，PROCESSED-已处理，IGNORED-已忽略
 */
@Data
@TableName("job_report")
public class JobReport {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long jobId;

    private Long reporterId;

    /** 收费诈骗 / 证件风险 / 刷单诈骗 / 薪资异常 / 其他 */
    private String reasonType;

    private String detail;

    private String status;

    private String handleRemark;

    private Long handlerId;

    private LocalDateTime createTime;

    private LocalDateTime handleTime;

    /** 被举报岗位标题（联表填充，不映射数据库列） */
    @TableField(exist = false)
    private String jobTitle;

    /** 举报学生姓名（联表填充，不映射数据库列） */
    @TableField(exist = false)
    private String reporterName;
}
