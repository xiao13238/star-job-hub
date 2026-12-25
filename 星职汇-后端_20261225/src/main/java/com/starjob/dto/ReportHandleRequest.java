package com.starjob.dto;

import lombok.Data;

/**
 * 举报处理请求
 * action：PROCESSED-已处理，IGNORED-忽略
 */
@Data
public class ReportHandleRequest {

    private String action;

    /** 处理备注 */
    private String remark;

    /** 是否同时下架被举报岗位 */
    private Boolean offlineJob;

    /** 是否限制被举报企业发岗（管理员手动勾选） */
    private Boolean banPublish;

    /** 限制天数：7/30，0 表示永久；不传走自动策略 */
    private Integer banDays;
}
