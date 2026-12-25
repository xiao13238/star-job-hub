package com.starjob.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 站内通知表
 * type：APPLY_SUCCESS-报名成功，APPROVED-审核通过，REJECTED-审核驳回，JOB_OFFLINE-岗位下架
 */
@Data
@TableName("notification")
public class Notification {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 接收人用户 ID */
    private Long userId;

    private String type;

    private String title;

    private String content;

    /** 关联业务类型，如 APPLICATION / JOB */
    private String refType;

    private Long refId;

    /** 是否已读：0-未读，1-已读 */
    private Integer isRead;

    private LocalDateTime createTime;
}
