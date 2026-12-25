package com.starjob.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 学生求职意向表
 */
@Data
@TableName("student_profile")
public class StudentProfile {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    /** 可工作时间，如：周末、周一三五晚 */
    private String availableTime;

    /** 期望薪资下限（元/小时） */
    private Integer expectedSalaryMin;

    /** 期望薪资上限（元/小时） */
    private Integer expectedSalaryMax;

    /** 技能，逗号分隔，如：文案,PPT,收银 */
    private String skills;

    /** 意向地点 */
    private String intendedLocation;

    /** 是否接受校内兼职：1-是，0-否 */
    private Integer acceptOnCampus;

    /** 是否接受校外兼职：1-是，0-否 */
    private Integer acceptOffCampus;

    private String intro;

    private LocalDateTime updateTime;
}
