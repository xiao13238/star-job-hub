package com.starjob.security;

import com.starjob.common.BusinessException;
import com.starjob.common.ResultCode;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * 从 SecurityContext 取当前登录用户
 */
public final class SecurityUtil {

    private SecurityUtil() {
    }

    public static LoginUser current() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof LoginUser)) {
            throw new BusinessException(ResultCode.UNAUTHORIZED, "未登录");
        }
        return (LoginUser) auth.getPrincipal();
    }

    public static Long currentUserId() {
        return current().getUserId();
    }

    public static String currentRole() {
        return current().getUser().getRole();
    }
}
