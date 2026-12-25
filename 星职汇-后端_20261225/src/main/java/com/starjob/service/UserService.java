package com.starjob.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.starjob.common.BusinessException;
import com.starjob.common.Constants;
import com.starjob.common.ResultCode;
import com.starjob.dto.LoginRequest;
import com.starjob.dto.RegisterRequest;
import com.starjob.entity.StudentProfile;
import com.starjob.entity.SysUser;
import com.starjob.mapper.StudentProfileMapper;
import com.starjob.mapper.SysUserMapper;
import com.starjob.security.JwtTokenProvider;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

/**
 * 用户注册 / 登录
 */
@Service
@RequiredArgsConstructor
public class UserService {

    private final SysUserMapper userMapper;
    private final StudentProfileMapper profileMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider tokenProvider;

    @Transactional
    public void register(RegisterRequest req) {
        Long count = userMapper.selectCount(
                new LambdaQueryWrapper<SysUser>().eq(SysUser::getUsername, req.getUsername()));
        if (count != null && count > 0) {
            throw new BusinessException("账号已存在");
        }
        SysUser user = new SysUser();
        user.setUsername(req.getUsername());
        user.setPassword(passwordEncoder.encode(req.getPassword()));
        user.setRealName(req.getRealName());
        user.setRole(req.getRole());
        user.setPhone(req.getPhone());
        user.setEnterpriseName(req.getEnterpriseName());
        user.setStatus("ENABLED");
        // 企业注册后需管理员核验资质；学生/管理员直接视为通过
        user.setVerifyStatus(Constants.ROLE_ENTERPRISE.equals(req.getRole()) ? "PENDING" : "APPROVED");
        user.setCreateTime(LocalDateTime.now());
        user.setUpdateTime(LocalDateTime.now());
        userMapper.insert(user);

        // 学生注册后初始化一条空意向记录
        if (Constants.ROLE_STUDENT.equals(req.getRole())) {
            StudentProfile profile = new StudentProfile();
            profile.setUserId(user.getId());
            profile.setAcceptOnCampus(1);
            profile.setAcceptOffCampus(1);
            profile.setUpdateTime(LocalDateTime.now());
            profileMapper.insert(profile);
        }
    }

    public Map<String, Object> login(LoginRequest req) {
        SysUser user = userMapper.selectOne(
                new LambdaQueryWrapper<SysUser>().eq(SysUser::getUsername, req.getUsername()));
        if (user == null || !passwordEncoder.matches(req.getPassword(), user.getPassword())) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "账号或密码错误");
        }
        if (!"ENABLED".equals(user.getStatus())) {
            throw new BusinessException("账号已被禁用，请联系管理员");
        }
        String token = tokenProvider.generateToken(user.getId(), user.getUsername(), user.getRole());
        Map<String, Object> result = new HashMap<>();
        result.put("token", token);
        result.put("userId", user.getId());
        result.put("role", user.getRole());
        result.put("username", user.getUsername());
        result.put("realName", user.getRealName());
        result.put("verifyStatus", user.getVerifyStatus());
        result.put("enterpriseName", user.getEnterpriseName());
        return result;
    }
}
