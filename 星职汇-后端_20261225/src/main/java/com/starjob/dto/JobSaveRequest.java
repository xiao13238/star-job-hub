package com.starjob.dto;

import lombok.Data;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;
import java.time.LocalDateTime;

@Data
public class JobSaveRequest {

    /** 编辑时传 ID，新增不传 */
    private Long id;

    @NotBlank(message = "岗位名称不能为空")
    private String title;

    /** ON_CAMPUS / OFF_CAMPUS */
    @NotBlank(message = "岗位类型不能为空")
    private String jobType;

    @NotBlank(message = "工作地点不能为空")
    private String location;

    /** 校内：校园区域 */
    private String campusArea;

    /** 校内：负责老师/对接部门 */
    private String contactDepartment;

    private String workTime;

    /** 校外：通勤距离 */
    private Integer commuteDistance;

    /** 校外：是否需要外出 */
    private Integer needOut;

    /** 校外：是否提供交通信息 */
    private Integer trafficInfo;

    private Integer salaryMin;

    private Integer salaryMax;

    private String requirement;

    private String description;

    @NotNull(message = "报名截止时间不能为空")
    private LocalDateTime deadline;

    private String contact;

    /** 校外岗资质说明/材料编号（企业提交，不能自行授予安心标） */
    private String qualMaterial;
}
