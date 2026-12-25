package com.starjob.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.starjob.dto.JobApplyStats;
import com.starjob.entity.Application;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.Collection;
import java.util.List;

public interface ApplicationMapper extends BaseMapper<Application> {

    /**
     * 按岗位批量聚合报名数量。
     * 有效报名：PENDING / APPROVED / REJECTED；CANCELED（学生取消）、EXPIRED（过期）不计入报名热度。
     * 一人对同一岗位仅一条记录，因此 COUNT/SUM 即报名人数。
     */
    @Select("<script>"
            + "SELECT job_id AS jobId, "
            + "SUM(CASE WHEN status IN ('PENDING','APPROVED','REJECTED') THEN 1 ELSE 0 END) AS applyCount, "
            + "SUM(CASE WHEN status = 'PENDING' THEN 1 ELSE 0 END) AS pendingCount, "
            + "SUM(CASE WHEN status = 'APPROVED' THEN 1 ELSE 0 END) AS approvedCount "
            + "FROM application "
            + "WHERE job_id IN "
            + "<foreach collection='jobIds' item='jid' open='(' separator=',' close=')'>#{jid}</foreach> "
            + "GROUP BY job_id"
            + "</script>")
    List<JobApplyStats> countStatsByJobIds(@Param("jobIds") Collection<Long> jobIds);
}
