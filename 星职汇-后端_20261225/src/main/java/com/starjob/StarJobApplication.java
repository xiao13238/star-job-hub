package com.starjob;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 星职汇——校园兼职智能匹配与审核平台 启动类
 *
 * 技术栈：Spring Boot + Spring Security + MyBatis-Plus + MySQL + Redis + RabbitMQ + Dify
 */
@SpringBootApplication
@EnableScheduling
@MapperScan("com.starjob.mapper")
public class StarJobApplication {

    public static void main(String[] args) {
        SpringApplication.run(StarJobApplication.class, args);
    }
}
