package com.starjob.dto;

import lombok.Data;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;

@Data
public class ReviewRequest {

    @NotNull(message = "报名记录 ID 不能为空")
    private Long applicationId;

    /** APPROVED / REJECTED */
    @NotBlank(message = "审核结果不能为空")
    private String result;

    /** 驳回原因（驳回时必填） */
    private String rejectReason;

    /** 审核意见 */
    private String comment;
}
