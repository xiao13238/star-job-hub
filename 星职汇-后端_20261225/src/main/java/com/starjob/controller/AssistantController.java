package com.starjob.controller;

import com.starjob.client.DifyClient;
import com.starjob.common.Constants;
import com.starjob.common.Result;
import com.starjob.security.SecurityUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

/**
 * Dify 智能小助手：安全问答、岗位润色、报名前安全提醒。
 * 注意：Dify 仅做辅助，不参与审核决策、不直接修改数据库。
 */
@RestController
@RequestMapping("/assistant")
@RequiredArgsConstructor
public class AssistantController {

    private final DifyClient difyClient;

    /** 安全问答（Dify 知识库） */
    @PostMapping("/chat")
    public Result<Map<String, String>> chat(@RequestBody Map<String, String> body) {
        String query = body.get("query");
        String answer = difyClient.safetyAnswer(query, String.valueOf(SecurityUtil.currentUserId()));
        Map<String, String> resp = new HashMap<>();
        resp.put("answer", answer);
        return Result.success(resp);
    }

    /** 岗位描述润色（企业端，Dify 只整理表达，不新增薪资福利） */
    @PostMapping("/polish")
    public Result<Map<String, String>> polish(@RequestBody Map<String, String> body) {
        String polished = difyClient.polishDescription(body.get("rawDescription"));
        Map<String, String> resp = new HashMap<>();
        resp.put("polished", polished);
        return Result.success(resp);
    }

    /** 报名前安全提醒：按校内/校外返回固定规则提醒（后端规则，非 Dify 决策） */
    @GetMapping("/safety-tip")
    public Result<Map<String, String>> safetyTip(@RequestParam String jobType) {
        String tip;
        if (Constants.TYPE_ON_CAMPUS.equals(jobType)) {
            tip = "校内兼职：请核对工作地点是否在校园内、对接部门/负责老师是否真实，确认工作时间不影响上课。";
        } else {
            tip = "校外兼职：请把工作地点和上下班时间告诉同学或家人，尽量白天或多人同行，注意通勤路线，不前往偏僻地点，不接受扣押证件，不轻易泄露身份证和银行卡信息。";
        }
        Map<String, String> resp = new HashMap<>();
        resp.put("tip", tip);
        return Result.success(resp);
    }
}
