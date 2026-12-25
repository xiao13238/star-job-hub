package com.starjob.common;

/**
 * 全局常量：角色、岗位类型、报名状态、缓存 Key、MQ 常量
 */
public final class Constants {

    private Constants() {
    }

    // ---------- 角色 ----------
    public static final String ROLE_STUDENT = "STUDENT";
    public static final String ROLE_ENTERPRISE = "ENTERPRISE";
    public static final String ROLE_ADMIN = "ADMIN";

    // ---------- 岗位类型 ----------
    public static final String TYPE_ON_CAMPUS = "ON_CAMPUS";
    public static final String TYPE_OFF_CAMPUS = "OFF_CAMPUS";

    // ---------- 岗位状态 ----------
    /** 待管理员审核 */
    public static final String JOB_PENDING = "PENDING";
    /** 审核通过、招聘中（上架） */
    public static final String JOB_ONLINE = "ONLINE";
    /** 企业主动下架 */
    public static final String JOB_OFFLINE = "OFFLINE";
    /** 已过报名截止时间 */
    public static final String JOB_EXPIRED = "EXPIRED";
    /** 审核驳回 */
    public static final String JOB_REJECTED = "REJECTED";

    // ---------- 报名状态 ----------
    public static final String APPLY_PENDING = "PENDING";
    public static final String APPLY_APPROVED = "APPROVED";
    public static final String APPLY_REJECTED = "REJECTED";
    public static final String APPLY_CANCELED = "CANCELED";
    public static final String APPLY_EXPIRED = "EXPIRED";

    // ---------- 通知类型 ----------
    public static final String NOTICE_APPLY_SUCCESS = "APPLY_SUCCESS";
    public static final String NOTICE_APPROVED = "APPROVED";
    public static final String NOTICE_REJECTED = "REJECTED";
    public static final String NOTICE_JOB_OFFLINE = "JOB_OFFLINE";
    public static final String NOTICE_JOB_APPROVED = "JOB_APPROVED";
    public static final String NOTICE_JOB_REJECTED = "JOB_REJECTED";

    // ---------- Redis 缓存 Key 前缀 ----------
    public static final String CACHE_JOB_DETAIL = "starjob:job:detail:";
    public static final String CACHE_HOT_JOBS = "starjob:job:hot";
    public static final String CACHE_RECOMMEND = "starjob:recommend:ai-v1:";
    /** 启用中的风险关键词词库缓存 */
    public static final String CACHE_RISK_WORDS = "starjob:risk:words";
    /** 企业发岗封禁标记缓存前缀（权威状态以数据库为准） */
    public static final String CACHE_PUBLISH_BAN = "starjob:ent:ban:";

    // ---------- RabbitMQ 队列 / 交换机 / 路由键 ----------
    public static final String NOTICE_EXCHANGE = "starjob.notice.exchange";
    public static final String NOTICE_QUEUE = "starjob.notice.queue";
    public static final String NOTICE_ROUTING_KEY = "notice.#";
}
