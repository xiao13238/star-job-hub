package com.starjob.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 审核记录表：保留每次审核动作与意见，供双方查询历史
 */
@Data
@TableName("review_record")
public class ReviewRecord {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long applicationId;

    /** 审核人（企业用户）ID */
    private Long reviewerId;

    /** APPROVED-通过，REJECTED-驳回 */
    private String result;

    /** 审核意见 / 驳回原因 */
    private String comment;

    private LocalDateTime createTime;
}
