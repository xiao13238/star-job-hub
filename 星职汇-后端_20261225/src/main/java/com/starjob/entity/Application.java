package com.starjob.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 报名记录表
 * status：PENDING-待审核，APPROVED-已通过，REJECTED-已驳回，CANCELED-已取消，EXPIRED-已截止
 */
@Data
@TableName("application")
public class Application {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long studentId;

    private Long jobId;

    private Long enterpriseUserId;

    /** PENDING / APPROVED / REJECTED / CANCELED / EXPIRED */
    private String status;

    /** 驳回原因（驳回时必填） */
    private String rejectReason;

    private LocalDateTime applyTime;

    private LocalDateTime reviewTime;

    private LocalDateTime cancelTime;

    private LocalDateTime updateTime;

    // -------- 以下为联表展示字段，不映射数据库列 --------

    @TableField(exist = false)
    private String jobTitle;

    @TableField(exist = false)
    private String jobType;

    @TableField(exist = false)
    private String jobLocation;

    @TableField(exist = false)
    private Integer salaryMin;

    @TableField(exist = false)
    private Integer salaryMax;

    @TableField(exist = false)
    private String studentName;

    @TableField(exist = false)
    private String studentPhone;
}
