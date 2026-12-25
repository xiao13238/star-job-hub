-- ============================================================
-- 星职汇 安全四功能增量脚本（不删除/不改动存量数据）
-- 库：xingzhihui  端口：3308  MySQL 9.x
-- 功能：
--   1) 校外岗资质核验安心标（job 加字段）
--   2) 风险关键词自动扫描快照（job 加字段）
--   3) 学生校外行程一键报备（新表 trip_report）
--   4) 举报核实后限制企业发岗（sys_user 加字段）
-- 说明：仅执行一次；重复执行 ALTER 提示列已存在可忽略。
-- ============================================================
SET NAMES utf8mb4;
USE xingzhihui;

-- ---------- 1+2. 岗位：安心标 / 资质材料 / 风险扫描 ----------
ALTER TABLE job
    ADD COLUMN trust_badge   TINYINT      NOT NULL DEFAULT 0 COMMENT '校外资质核验安心标 1是0否' AFTER suspicious,
    ADD COLUMN qual_material VARCHAR(500) NULL COMMENT '企业提交的资质说明/材料编号' AFTER trust_badge,
    ADD COLUMN qual_remark   VARCHAR(255) NULL COMMENT '资质核验备注' AFTER qual_material,
    ADD COLUMN qual_time     DATETIME     NULL COMMENT '资质核验时间' AFTER qual_remark,
    ADD COLUMN qual_auditor  BIGINT       NULL COMMENT '资质核验管理员ID' AFTER qual_time,
    ADD COLUMN risk_hits     VARCHAR(255) NULL COMMENT '命中风险词，逗号分隔' AFTER qual_auditor,
    ADD COLUMN risk_level    VARCHAR(8)   NOT NULL DEFAULT 'NONE' COMMENT '风险等级 HIGH/MID/NONE' AFTER risk_hits;

-- ---------- 4. 企业：发岗限制 + 累计违规 ----------
ALTER TABLE sys_user
    ADD COLUMN publish_banned      TINYINT      NOT NULL DEFAULT 0 COMMENT '是否禁止发岗 1是0否' AFTER verify_time,
    ADD COLUMN ban_reason          VARCHAR(255) NULL COMMENT '限制发岗原因' AFTER publish_banned,
    ADD COLUMN ban_until           DATETIME     NULL COMMENT '解封时间；NULL且publish_banned=1为永久' AFTER ban_reason,
    ADD COLUMN violation_count     INT          NOT NULL DEFAULT 0 COMMENT '被核实举报累计次数' AFTER ban_until,
    ADD COLUMN last_violation_time DATETIME     NULL COMMENT '最近一次核实违规时间' AFTER violation_count;

-- ---------- 3. 学生校外行程报备 ----------
CREATE TABLE IF NOT EXISTS trip_report (
    id                BIGINT AUTO_INCREMENT PRIMARY KEY,
    student_id        BIGINT NOT NULL COMMENT '报备学生ID',
    job_id            BIGINT NULL COMMENT '关联岗位ID（可空）',
    job_title         VARCHAR(120) NULL COMMENT '岗位名称快照',
    enterprise_name   VARCHAR(120) NULL COMMENT '企业名称快照',
    address           VARCHAR(255) NOT NULL COMMENT '报备地点/面试地址',
    contact_name      VARCHAR(64)  NULL COMMENT '现场联系人',
    contact_phone     VARCHAR(32)  NULL COMMENT '联系电话',
    start_time        DATETIME NOT NULL COMMENT '出发/到场时间',
    expected_end_time DATETIME NULL COMMENT '预计结束时间',
    emergency_name    VARCHAR(64)  NOT NULL COMMENT '紧急联系人姓名',
    emergency_phone   VARCHAR(32)  NOT NULL COMMENT '紧急联系人电话',
    status            VARCHAR(16) NOT NULL DEFAULT 'ACTIVE'
                      COMMENT 'ACTIVE进行中/SAFE已安全结束/CANCELED已取消',
    checkin_time      DATETIME NULL COMMENT '安全结束时间',
    remark            VARCHAR(255) NULL COMMENT '备注',
    create_time       DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time       DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    deleted           TINYINT NOT NULL DEFAULT 0 COMMENT '逻辑删除',
    KEY idx_trip_student (student_id, status),
    KEY idx_trip_job (job_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='学生校外行程报备';
