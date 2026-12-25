package com.starjob.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.starjob.common.Result;
import com.starjob.common.ResultCode;
import com.starjob.security.JwtAuthFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.nio.charset.StandardCharsets;
import java.util.Collections;

/**
 * Spring Security 配置：
 * 1. 登录认证由 JWT 过滤器完成；
 * 2. 接口级角色控制（学生/企业/管理员），后端强制校验，不仅是前端隐藏按钮；
 * 3. 无状态会话，关闭 CSRF。
 */
@Configuration
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtAuthFilter jwtAuthFilter;

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
                .csrf().disable()
                .cors().configurationSource(corsSource())
                .and()
                .sessionManagement().sessionCreationPolicy(SessionCreationPolicy.STATELESS)
                .and()
                .authorizeRequests()
                // 放行：登录、注册、前端静态资源
                .antMatchers("/auth/login", "/auth/register", "/error",
                        "/", "/index.html", "/css/**", "/js/**", "/img/**", "/favicon.ico").permitAll()
                // 角色隔离
                .antMatchers("/student/**").hasRole("STUDENT")
                .antMatchers("/enterprise/**").hasRole("ENTERPRISE")
                .antMatchers("/admin/**").hasRole("ADMIN")
                // 其余业务接口登录即可访问
                .anyRequest().authenticated()
                .and()
                .exceptionHandling()
                .authenticationEntryPoint((req, resp, ex) -> writeJson(resp, HttpStatus.UNAUTHORIZED,
                        Result.fail(ResultCode.UNAUTHORIZED, "未登录或登录已过期")))
                .accessDeniedHandler((req, resp, ex) -> writeJson(resp, HttpStatus.FORBIDDEN,
                        Result.fail(ResultCode.FORBIDDEN, "没有操作权限")))
                .and()
                .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    private CorsConfigurationSource corsSource() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOriginPatterns(Collections.singletonList("*"));
        config.setAllowedMethods(Collections.singletonList("*"));
        config.setAllowedHeaders(Collections.singletonList("*"));
        config.setAllowCredentials(true);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }

    private void writeJson(javax.servlet.http.HttpServletResponse resp, HttpStatus status, Result<?> body)
            throws java.io.IOException {
        resp.setStatus(status.value());
        resp.setContentType(MediaType.APPLICATION_JSON_VALUE);
        resp.setCharacterEncoding(StandardCharsets.UTF_8.name());
        resp.getWriter().write(new ObjectMapper().writeValueAsString(body));
    }
}
