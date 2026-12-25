package com.starjob.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 岗位风险关键词
 */
@Data
@TableName("risk_keyword")
public class RiskKeyword {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String word;

    private String category;

    /** 1-启用，0-停用 */
    private Integer enabled;

    private LocalDateTime createTime;
}
