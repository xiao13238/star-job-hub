package com.starjob.dto;

import lombok.Data;

@Data
public class JobQueryRequest {

    /** 全部 / ON_CAMPUS / OFF_CAMPUS */
    private String jobType;

    /** 关键词（岗位名称 / 要求） */
    private String keyword;

    private String location;

    private Integer salaryMin;

    private Integer salaryMax;

    private String workTime;

    private Integer page = 1;

    private Integer size = 10;
}
