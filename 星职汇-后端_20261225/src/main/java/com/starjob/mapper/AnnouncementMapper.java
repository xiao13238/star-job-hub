package com.starjob.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.starjob.entity.Announcement;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface AnnouncementMapper extends BaseMapper<Announcement> {
}
