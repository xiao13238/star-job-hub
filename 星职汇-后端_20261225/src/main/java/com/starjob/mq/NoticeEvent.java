package com.starjob.mq;

import lombok.Data;

import java.io.Serializable;

/**
 * 通知消息体（生产者 -> MQ -> 监听器）
 */
@Data
public class NoticeEvent implements Serializable {

    private Long userId;
    private String type;
    private String title;
    private String content;
    private String refType;
    private Long refId;
}
