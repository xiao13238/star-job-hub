-- ============================================================
-- 星职汇 管理员端扩充：企业核验 / 举报处理 / 安全公告 / 风险关键词
-- 库：xingzhihui   字符集：utf8mb4
-- 说明：本脚本仅执行一次；重复执行 ALTER 可能提示列已存在，可忽略。
-- ============================================================
SET NAMES utf8mb4;

-- ---------- 1. 企业账号核验字段（企业即 sys_user 中 role=ENTERPRISE） ----------
ALTER TABLE sys_user
    ADD COLUMN verify_status VARCHAR(16) NOT NULL DEFAULT 'PENDING'
        COMMENT '企业核验状态：PENDING待核验/APPROVED已通过/REJECTED已驳回' AFTER status,
    ADD COLUMN verify_remark VARCHAR(255) NULL COMMENT '核验意见/驳回原因' AFTER verify_status,
    ADD COLUMN verify_time DATETIME NULL COMMENT '最近核验时间' AFTER verify_remark,
    ADD COLUMN auditor_id BIGINT NULL COMMENT '核验管理员ID' AFTER verify_time;

-- 存量企业（含演示账号 ent1）默认视为已核验
UPDATE sys_user SET verify_status = 'APPROVED' WHERE role = 'ENTERPRISE';
UPDATE sys_user SET verify_status = 'APPROVED' WHERE role IN ('STUDENT', 'ADMIN');

-- ---------- 2. 学生举报表 ----------
CREATE TABLE IF NOT EXISTS job_report (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    job_id        BIGINT NOT NULL COMMENT '被举报岗位ID',
    reporter_id   BIGINT NOT NULL COMMENT '举报学生用户ID',
    reason_type   VARCHAR(32) NOT NULL COMMENT '举报类型',
    detail        VARCHAR(500) NULL COMMENT '举报说明',
    status        VARCHAR(16) NOT NULL DEFAULT 'PENDING'
                  COMMENT 'PENDING待处理/PROCESSED已处理/IGNORED已忽略',
    handle_remark VARCHAR(255) NULL COMMENT '处理备注',
    handler_id    BIGINT NULL COMMENT '处理管理员ID',
    create_time   DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '举报时间',
    handle_time   DATETIME NULL COMMENT '处理时间',
    KEY idx_report_status (status),
    KEY idx_report_job (job_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='岗位/企业举报记录';

-- ---------- 3. 安全公告表 ----------
CREATE TABLE IF NOT EXISTS announcement (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    title        VARCHAR(120) NOT NULL COMMENT '公告标题',
    content      TEXT NOT NULL COMMENT '公告正文',
    status       VARCHAR(16) NOT NULL DEFAULT 'PUBLISHED'
                 COMMENT 'PUBLISHED已发布/OFFLINE已下线',
    publisher_id BIGINT NULL COMMENT '发布管理员ID',
    create_time  DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time  DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    KEY idx_ann_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='平台安全公告';

-- ---------- 4. 风险关键词表 ----------
CREATE TABLE IF NOT EXISTS risk_keyword (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    word        VARCHAR(64) NOT NULL COMMENT '风险词',
    category    VARCHAR(32) NOT NULL DEFAULT '综合风险' COMMENT '分类',
    enabled     TINYINT NOT NULL DEFAULT 1 COMMENT '1启用 0停用',
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    UNIQUE KEY uk_risk_word (word)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='岗位风险关键词库';

-- ---------- 5. 演示数据 ----------
INSERT IGNORE INTO risk_keyword (word, category, enabled) VALUES
    ('押金',   '收费诈骗', 1),
    ('会费',   '收费诈骗', 1),
    ('服装费', '收费诈骗', 1),
    ('培训费', '收费诈骗', 1),
    ('刷单',   '刷单诈骗', 1),
    ('充值',   '刷单诈骗', 1),
    ('扣押证件', '证件风险', 1),
    ('身份证抵押', '证件风险', 1),
    ('高薪日结', '薪资异常', 1),
    ('传销',   '其他风险', 1);

INSERT IGNORE INTO announcement (id, title, content, status, publisher_id) VALUES
    (1, '警惕“先交费后入职”类兼职诈骗',
     '凡以押金、服装费、培训费、体检费、刷单垫资等名义要求提前转账的，均可能是诈骗。请通过平台内沟通并保留聊天、招聘页面和转账记录，遇到可疑岗位可在岗位详情页直接举报。',
     'PUBLISHED', 1),
    (2, '关于规范兼职协议与证件保管的提醒',
     '正规兼职不得扣押身份证、学生证原件，不得要求提供银行卡密码或短信验证码。入职前请确认工作内容、薪资结算方式与时间，并尽量签订书面或电子协议。',
     'PUBLISHED', 1);

INSERT IGNORE INTO job_report (id, job_id, reporter_id, reason_type, detail, status) VALUES
    (1, 1, 3, '收费诈骗', '该岗位沟通时要求先交 200 元服装押金，疑似收费诈骗，请管理员核实。', 'PENDING');
