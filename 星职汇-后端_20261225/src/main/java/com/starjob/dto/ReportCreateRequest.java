package com.starjob.dto;

import lombok.Data;

/**
 * 学生提交举报请求
 */
@Data
public class ReportCreateRequest {

    private Long jobId;

    /** 举报类型 */
    private String reasonType;

    /** 举报说明 */
    private String detail;
}
