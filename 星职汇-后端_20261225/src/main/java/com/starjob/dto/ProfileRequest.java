package com.starjob.dto;

import lombok.Data;

@Data
public class ProfileRequest {

    private String availableTime;
    private Integer expectedSalaryMin;
    private Integer expectedSalaryMax;
    private String skills;
    private String intendedLocation;
    private Integer acceptOnCampus;
    private Integer acceptOffCampus;
    private String intro;
}
