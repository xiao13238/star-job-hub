package com.starjob.config;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.starjob.common.Constants;
import com.starjob.entity.SysUser;
import com.starjob.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * 启动时初始化默认管理员（管理员不开放注册入口）
 * 默认账号：admin / admin123456，首次登录后请修改密码
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DataInitializer implements CommandLineRunner {

    private final SysUserMapper userMapper;
    private final PasswordEncoder passwordEncoder;

    @Override
    public void run(String... args) {
        Long adminCount = userMapper.selectCount(
                new LambdaQueryWrapper<SysUser>().eq(SysUser::getRole, Constants.ROLE_ADMIN));
        if (adminCount == null || adminCount == 0) {
            SysUser admin = new SysUser();
            admin.setUsername("admin");
            admin.setPassword(passwordEncoder.encode("admin123456"));
            admin.setRealName("平台管理员");
            admin.setRole(Constants.ROLE_ADMIN);
            admin.setStatus("ENABLED");
            admin.setCreateTime(LocalDateTime.now());
            admin.setUpdateTime(LocalDateTime.now());
            userMapper.insert(admin);
            log.info("已初始化默认管理员账号 admin / admin123456");
        }
    }
}
