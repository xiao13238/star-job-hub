package com.starjob.dto;

import lombok.Data;

/**
 * 安全公告新增 / 编辑请求
 */
@Data
public class AnnouncementRequest {

    private String title;

    private String content;

    /** PUBLISHED-发布，OFFLINE-草稿/下线 */
    private String status;
}
