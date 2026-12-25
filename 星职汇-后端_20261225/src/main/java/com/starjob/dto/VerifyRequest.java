package com.starjob.dto;

import lombok.Data;

/**
 * 企业核验审核请求
 */
@Data
public class VerifyRequest {

    /** true-通过，false-驳回 */
    private Boolean approved;

    /** 核验意见 / 驳回原因（驳回时建议填写） */
    private String remark;
}
