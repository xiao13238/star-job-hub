package com.starjob.dto;

import lombok.Data;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Pattern;

@Data
public class RegisterRequest {

    @NotBlank(message = "账号不能为空")
    private String username;

    @NotBlank(message = "密码不能为空")
    private String password;

    /** STUDENT / ENTERPRISE；管理员由后台初始化，不在注册入口开放 */
    @NotBlank(message = "角色不能为空")
    @Pattern(regexp = "STUDENT|ENTERPRISE", message = "注册角色只能是学生或企业")
    private String role;

    private String realName;

    private String phone;

    /** 企业名称（企业角色填写） */
    private String enterpriseName;
}
