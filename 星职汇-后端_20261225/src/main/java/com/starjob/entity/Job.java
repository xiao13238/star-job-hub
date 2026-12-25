package com.starjob.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 岗位表
 * jobType：ON_CAMPUS-校内兼职，OFF_CAMPUS-校外兼职
 * status：PENDING-待审核，ONLINE-审核通过招聘中，REJECTED-审核驳回，OFFLINE-已下架，EXPIRED-已截止
 */
@Data
@TableName("job")
public class Job {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 发布企业用户 ID */
    private Long enterpriseUserId;

    private String title;

    /** ON_CAMPUS / OFF_CAMPUS */
    private String jobType;

    /** 工作地点 */
    private String location;

    /** 校内：所属校园区域 */
    private String campusArea;

    /** 校内：负责老师 / 对接部门 */
    private String contactDepartment;

    /** 工作时间 */
    private String workTime;

    /** 校外：通勤距离（公里） */
    private Integer commuteDistance;

    /** 校外：是否需要外出：1-是，0-否 */
    private Integer needOut;

    /** 校外：是否提供交通信息：1-是，0-否 */
    private Integer trafficInfo;

    /** 薪资下限（元/小时） */
    private Integer salaryMin;

    /** 薪资上限（元/小时） */
    private Integer salaryMax;

    /** 岗位要求 */
    private String requirement;

    /** 岗位描述 */
    private String description;

    /** 报名截止时间 */
    private LocalDateTime deadline;

    /** 联系方式 */
    private String contact;

    /** PENDING / ONLINE / REJECTED / OFFLINE / EXPIRED */
    private String status;

    /** 浏览量（热门岗位统计用） */
    private Integer viewCount;

    /** 可疑/信息不完整标记：1-可疑，0-正常；校外岗位缺对接信息时置 1，不进入高优先级推荐 */
    private Integer suspicious;

    /** 校外资质核验安心标：1-已核验，0-未核验 */
    private Integer trustBadge;

    /** 企业提交的资质说明/材料编号 */
    private String qualMaterial;

    /** 资质核验备注 */
    private String qualRemark;

    /** 资质核验时间 */
    private LocalDateTime qualTime;

    /** 资质核验管理员 ID */
    private Long qualAuditor;

    /** 风险扫描命中词，逗号分隔 */
    private String riskHits;

    /** 风险等级：HIGH/MID/NONE */
    private String riskLevel;

    /** 审核意见或驳回原因 */
    private String auditRemark;

    /** 最近审核时间 */
    private LocalDateTime auditTime;

    /** 审核管理员用户 ID */
    private Long auditorId;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;

    @TableLogic
    private Integer deleted;

    /** 发布企业名称（联表/批量填充，不映射数据库列） */
    @TableField(exist = false)
    private String enterpriseName;

    /** 有效报名人数（待审核+已通过+已驳回，不含取消/过期），聚合填充 */
    @TableField(exist = false)
    private Integer applyCount;

    /** 待审核报名人数，聚合填充（企业端提醒处理） */
    @TableField(exist = false)
    private Integer pendingCount;

    /** 已通过/录用人数，聚合填充 */
    @TableField(exist = false)
    private Integer approvedCount;

    /** 发布企业核验状态 PENDING/APPROVED/REJECTED，聚合填充（学生端信任展示） */
    @TableField(exist = false)
    private String enterpriseVerifyStatus;

    /** 发布企业累计核实违规次数，聚合填充（学生端信任展示） */
    @TableField(exist = false)
    private Integer enterpriseViolationCount;
}
