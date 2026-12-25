package com.starjob.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 用户表：学生 STUDENT / 企业 ENTERPRISE / 管理员 ADMIN
 */
@Data
@TableName("sys_user")
public class SysUser {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 登录账号 */
    private String username;

    /** BCrypt 加密后的密码 */
    private String password;

    /** 姓名 / 联系人姓名 */
    private String realName;

    /** 角色：STUDENT-学生，ENTERPRISE-企业/商家，ADMIN-管理员 */
    private String role;

    private String phone;

    /** 企业名称（企业角色填写） */
    private String enterpriseName;

    /** 账号状态：ENABLED-启用，DISABLED-禁用 */
    private String status;

    /** 企业核验状态：PENDING-待核验，APPROVED-已通过，REJECTED-已驳回 */
    private String verifyStatus;

    /** 核验意见 / 驳回原因 */
    private String verifyRemark;

    /** 最近核验时间 */
    private LocalDateTime verifyTime;

    /** 核验管理员 ID */
    private Long auditorId;

    /** 是否禁止发布岗位：1-禁止，0-正常 */
    private Integer publishBanned;

    /** 限制发岗原因 */
    private String banReason;

    /** 解封时间；为空且 publishBanned=1 表示永久封禁 */
    private LocalDateTime banUntil;

    /** 举报核实累计违规次数 */
    private Integer violationCount;

    /** 最近一次核实违规时间 */
    private LocalDateTime lastViolationTime;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;

    @TableLogic
    private Integer deleted;
}
