SET NAMES utf8mb4;
USE xingzhihui;

-- 岗位审核流：PENDING 待审核 / ONLINE 已通过上架 / REJECTED 已驳回 / OFFLINE 已下架 / EXPIRED 已截止
ALTER TABLE job
    ADD COLUMN audit_remark VARCHAR(500) NULL COMMENT '审核意见或驳回原因' AFTER suspicious,
    ADD COLUMN audit_time   DATETIME     NULL COMMENT '最近审核时间' AFTER audit_remark,
    ADD COLUMN auditor_id   BIGINT       NULL COMMENT '审核管理员用户ID' AFTER audit_time;

-- 存量岗位均为此前已上架数据，保持 ONLINE，不进入待审核
UPDATE job SET status = 'ONLINE' WHERE status IS NULL OR status = '';
