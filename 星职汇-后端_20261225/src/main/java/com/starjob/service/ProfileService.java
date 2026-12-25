package com.starjob.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.starjob.common.BusinessException;
import com.starjob.dto.ProfileRequest;
import com.starjob.entity.StudentProfile;
import com.starjob.mapper.StudentProfileMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * 学生求职意向
 */
@Service
@RequiredArgsConstructor
public class ProfileService {

    private final StudentProfileMapper profileMapper;

    public StudentProfile getByStudent(Long studentId) {
        return profileMapper.selectOne(
                new LambdaQueryWrapper<StudentProfile>().eq(StudentProfile::getUserId, studentId));
    }

    @Transactional
    public void saveProfile(Long studentId, ProfileRequest req) {
        StudentProfile profile = getByStudent(studentId);
        if (profile == null) {
            profile = new StudentProfile();
            profile.setUserId(studentId);
        }
        profile.setAvailableTime(req.getAvailableTime());
        profile.setExpectedSalaryMin(req.getExpectedSalaryMin());
        profile.setExpectedSalaryMax(req.getExpectedSalaryMax());
        profile.setSkills(req.getSkills());
        profile.setIntendedLocation(req.getIntendedLocation());
        profile.setAcceptOnCampus(req.getAcceptOnCampus() == null ? 1 : req.getAcceptOnCampus());
        profile.setAcceptOffCampus(req.getAcceptOffCampus() == null ? 1 : req.getAcceptOffCampus());
        profile.setIntro(req.getIntro());
        profile.setUpdateTime(LocalDateTime.now());

        if (profile.getId() == null) {
            profileMapper.insert(profile);
        } else {
            profileMapper.updateById(profile);
        }
    }
}
