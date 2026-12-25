-- =====================================================================
-- 星职汇——校园兼职智能匹配与审核平台  数据库建表脚本
-- 数据库：MySQL 8.0，字符集 utf8mb4
-- 说明：状态/角色均以字符串枚举保存，后端常量与本表注释保持一致
-- =====================================================================

CREATE DATABASE IF NOT EXISTS `xingzhihui`
    DEFAULT CHARACTER SET utf8mb4
    DEFAULT COLLATE utf8mb4_general_ci;

USE `xingzhihui`;

-- ---------------------------------------------------------------------
-- 1. 用户表：学生 / 企业 / 管理员
-- ---------------------------------------------------------------------
DROP TABLE IF EXISTS `sys_user`;
CREATE TABLE `sys_user` (
    `id`               BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `username`         VARCHAR(50)  NOT NULL COMMENT '登录账号',
    `password`         VARCHAR(100) NOT NULL COMMENT 'BCrypt 加密密码',
    `real_name`        VARCHAR(50)  DEFAULT NULL COMMENT '姓名/联系人',
    `role`             VARCHAR(20)  NOT NULL COMMENT 'STUDENT-学生, ENTERPRISE-企业, ADMIN-管理员',
    `phone`            VARCHAR(20)  DEFAULT NULL COMMENT '手机号',
    `enterprise_name`  VARCHAR(100) DEFAULT NULL COMMENT '企业名称（企业角色）',
    `status`           VARCHAR(20)  NOT NULL DEFAULT 'ENABLED' COMMENT 'ENABLED-启用, DISABLED-禁用',
    `create_time`      DATETIME     DEFAULT CURRENT_TIMESTAMP,
    `update_time`      DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    `deleted`          TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除：0-否,1-是',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_username` (`username`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '用户表';

-- ---------------------------------------------------------------------
-- 2. 学生求职意向表
-- ---------------------------------------------------------------------
DROP TABLE IF EXISTS `student_profile`;
CREATE TABLE `student_profile` (
    `id`                   BIGINT      NOT NULL AUTO_INCREMENT,
    `user_id`              BIGINT      NOT NULL COMMENT '学生用户 ID',
    `available_time`       VARCHAR(200) DEFAULT NULL COMMENT '可工作时间',
    `expected_salary_min`  INT         DEFAULT NULL COMMENT '期望薪资下限(元/小时)',
    `expected_salary_max`  INT         DEFAULT NULL COMMENT '期望薪资上限(元/小时)',
    `skills`               VARCHAR(300) DEFAULT NULL COMMENT '技能，逗号分隔',
    `intended_location`    VARCHAR(100) DEFAULT NULL COMMENT '意向地点',
    `accept_on_campus`     TINYINT     NOT NULL DEFAULT 1 COMMENT '是否接受校内：1-是,0-否',
    `accept_off_campus`    TINYINT     NOT NULL DEFAULT 1 COMMENT '是否接受校外：1-是,0-否',
    `intro`                VARCHAR(500) DEFAULT NULL COMMENT '自我介绍',
    `update_time`          DATETIME    DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_id` (`user_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '学生求职意向表';

-- ---------------------------------------------------------------------
-- 3. 岗位表（校内 / 校外分类字段独立落库，不仅写在标题里）
-- ---------------------------------------------------------------------
DROP TABLE IF EXISTS `job`;
CREATE TABLE `job` (
    `id`                  BIGINT       NOT NULL AUTO_INCREMENT,
    `enterprise_user_id`  BIGINT       NOT NULL COMMENT '发布企业用户 ID',
    `title`               VARCHAR(100) NOT NULL COMMENT '岗位名称',
    `job_type`            VARCHAR(20)  NOT NULL COMMENT 'ON_CAMPUS-校内, OFF_CAMPUS-校外',
    `location`            VARCHAR(150) NOT NULL COMMENT '工作地点',
    `campus_area`         VARCHAR(100) DEFAULT NULL COMMENT '校内：所属校园区域',
    `contact_department`  VARCHAR(100) DEFAULT NULL COMMENT '校内：负责老师/对接部门',
    `work_time`           VARCHAR(100) DEFAULT NULL COMMENT '工作时间',
    `commute_distance`    INT          DEFAULT NULL COMMENT '校外：通勤距离(公里)',
    `need_out`            TINYINT      DEFAULT 0 COMMENT '校外：是否需要外出',
    `traffic_info`        TINYINT      DEFAULT 0 COMMENT '校外：是否提供交通信息',
    `salary_min`          INT          DEFAULT NULL COMMENT '薪资下限(元/小时)',
    `salary_max`          INT          DEFAULT NULL COMMENT '薪资上限(元/小时)',
    `requirement`         VARCHAR(500) DEFAULT NULL COMMENT '岗位要求',
    `description`         TEXT         COMMENT '岗位描述',
    `deadline`            DATETIME     NOT NULL COMMENT '报名截止时间',
    `contact`             VARCHAR(50)  DEFAULT NULL COMMENT '联系方式',
    `status`              VARCHAR(20)  NOT NULL DEFAULT 'ONLINE' COMMENT 'ONLINE-上架, OFFLINE-下架, EXPIRED-截止',
    `view_count`          INT          NOT NULL DEFAULT 0 COMMENT '浏览量',
    `suspicious`          TINYINT      NOT NULL DEFAULT 0 COMMENT '可疑/信息不完整：1-是,0-否',
    `create_time`         DATETIME     DEFAULT CURRENT_TIMESTAMP,
    `update_time`         DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    `deleted`             TINYINT      NOT NULL DEFAULT 0,
    PRIMARY KEY (`id`),
    KEY `idx_type_status` (`job_type`, `status`),
    KEY `idx_enterprise` (`enterprise_user_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '岗位表';

-- ---------------------------------------------------------------------
-- 4. 报名记录表（主流程：报名 -> 待审核 -> 通过/驳回/取消/截止）
-- ---------------------------------------------------------------------
DROP TABLE IF EXISTS `application`;
CREATE TABLE `application` (
    `id`                 BIGINT      NOT NULL AUTO_INCREMENT,
    `student_id`         BIGINT      NOT NULL COMMENT '学生用户 ID',
    `job_id`             BIGINT      NOT NULL COMMENT '岗位 ID',
    `enterprise_user_id` BIGINT      NOT NULL COMMENT '企业用户 ID（冗余便于查询）',
    `status`             VARCHAR(20) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING-待审核, APPROVED-已通过, REJECTED-已驳回, CANCELED-已取消, EXPIRED-已截止',
    `reject_reason`      VARCHAR(500) DEFAULT NULL COMMENT '驳回原因',
    `apply_time`         DATETIME    DEFAULT CURRENT_TIMESTAMP COMMENT '报名时间',
    `review_time`         DATETIME    DEFAULT NULL COMMENT '审核时间',
    `cancel_time`        DATETIME    DEFAULT NULL COMMENT '取消时间',
    `update_time`        DATETIME    DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_student_job` (`student_id`, `job_id`),
    KEY `idx_job` (`job_id`),
    KEY `idx_enterprise` (`enterprise_user_id`),
    KEY `idx_status` (`status`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '报名记录表';

-- ---------------------------------------------------------------------
-- 5. 审核记录表（每次审核动作留痕，双方可查历史）
-- ---------------------------------------------------------------------
DROP TABLE IF EXISTS `review_record`;
CREATE TABLE `review_record` (
    `id`             BIGINT      NOT NULL AUTO_INCREMENT,
    `application_id` BIGINT      NOT NULL COMMENT '报名记录 ID',
    `reviewer_id`    BIGINT      NOT NULL COMMENT '审核人(企业) ID',
    `result`         VARCHAR(20) NOT NULL COMMENT 'APPROVED-通过, REJECTED-驳回',
    `comment`        VARCHAR(500) DEFAULT NULL COMMENT '审核意见/驳回原因',
    `create_time`    DATETIME    DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_application` (`application_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '审核记录表';

-- ---------------------------------------------------------------------
-- 6. 站内通知表（由 RabbitMQ 异步写入）
-- ---------------------------------------------------------------------
DROP TABLE IF EXISTS `notification`;
CREATE TABLE `notification` (
    `id`          BIGINT      NOT NULL AUTO_INCREMENT,
    `user_id`     BIGINT      NOT NULL COMMENT '接收人 ID',
    `type`        VARCHAR(30) NOT NULL COMMENT 'APPLY_SUCCESS, APPROVED, REJECTED, JOB_OFFLINE',
    `title`       VARCHAR(100) NOT NULL,
    `content`     VARCHAR(500) DEFAULT NULL,
    `ref_type`     VARCHAR(20)  DEFAULT NULL COMMENT '关联业务类型',
    `ref_id`       BIGINT       DEFAULT NULL COMMENT '关联业务 ID',
    `is_read`      TINYINT      NOT NULL DEFAULT 0 COMMENT '0-未读,1-已读',
    `create_time`  DATETIME     DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    KEY `idx_user_read` (`user_id`, `is_read`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '站内通知表';
