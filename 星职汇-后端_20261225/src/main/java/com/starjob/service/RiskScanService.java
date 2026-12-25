package com.starjob.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.starjob.common.Constants;
import com.starjob.entity.RiskKeyword;
import com.starjob.mapper.RiskKeywordMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * 岗位风险词扫描：发布/修改岗位时用启用中的关键词库匹配标题、描述与要求。
 * 词库通过 Redis 缓存 10 分钟，管理员增删改关键词后主动清缓存。
 */
@Service
@RequiredArgsConstructor
public class RiskScanService {

    private final RiskKeywordMapper keywordMapper;
    private final CacheService cacheService;

    @SuppressWarnings("unchecked")
    public List<RiskKeyword> enabledWords() {
        Object cached = cacheService.get(Constants.CACHE_RISK_WORDS);
        if (cached instanceof List) {
            return (List<RiskKeyword>) cached;
        }
        List<RiskKeyword> words = keywordMapper.selectList(
                new LambdaQueryWrapper<RiskKeyword>().eq(RiskKeyword::getEnabled, 1));
        cacheService.set(Constants.CACHE_RISK_WORDS, words, 600);
        return words;
    }

    public ScanResult scan(String... texts) {
        StringBuilder all = new StringBuilder();
        if (texts != null) {
            for (String t : texts) {
                if (t != null) {
                    all.append(t).append(' ');
                }
            }
        }
        String content = all.toString();

        List<String> hits = new ArrayList<>();
        boolean high = false;
        for (RiskKeyword k : enabledWords()) {
            String word = k.getWord();
            if (word == null || word.trim().isEmpty()) {
                continue;
            }
            if (content.contains(word.trim()) && !hits.contains(word.trim())) {
                hits.add(word.trim());
                String category = k.getCategory() == null ? "" : k.getCategory();
                if (category.contains("诈骗") || category.contains("证件") || category.contains("薪资")) {
                    high = true;
                }
            }
        }
        String level = hits.isEmpty() ? "NONE" : (high ? "HIGH" : "MID");
        return new ScanResult(hits, level);
    }

    /** 扫描结果：命中词与风险等级 */
    public static class ScanResult {
        private final List<String> words;
        private final String level;

        public ScanResult(List<String> words, String level) {
            this.words = words;
            this.level = level;
        }

        public List<String> getWords() {
            return words;
        }

        public String getLevel() {
            return level;
        }
    }
}
