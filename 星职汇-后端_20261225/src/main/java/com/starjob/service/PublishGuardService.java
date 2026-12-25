package com.starjob.service;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.starjob.common.BusinessException;
import com.starjob.common.Constants;
import com.starjob.entity.SysUser;
import com.starjob.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * 企业发岗权限守卫：
 * 举报核实违规后可限时/永久限制发布岗位；发布与修改岗位前统一校验。
 * 封禁状态以数据库为准（管理员解封立即生效），Redis 仅保存可观测的封禁标记。
 */
@Service
@RequiredArgsConstructor
public class PublishGuardService {

    private final SysUserMapper userMapper;
    private final CacheService cacheService;

    /** 发布/修改岗位前调用；被限制且未到期则抛出业务异常，由前端 toast 展示。 */
    public void checkCanPublish(Long enterpriseId) {
        if (enterpriseId == null) {
            return;
        }
        SysUser ent = userMapper.selectById(enterpriseId);
        if (ent == null || !Constants.ROLE_ENTERPRISE.equals(ent.getRole())) {
            return;
        }
        boolean banned = ent.getPublishBanned() != null && ent.getPublishBanned() == 1;
        if (!banned) {
            return;
        }
        // 限时封禁已到期：自动解封
        if (ent.getBanUntil() != null && ent.getBanUntil().isBefore(LocalDateTime.now())) {
            unban(enterpriseId, null, "封禁到期自动解除");
            return;
        }
        String until = ent.getBanUntil() == null ? "永久" : ("至 " + ent.getBanUntil());
        String reason = ent.getBanReason() == null ? "多次违规，发岗权限被限制" : ent.getBanReason();
        throw new BusinessException("发岗权限已被限制（" + until + "）：" + reason + "。如有异议请联系管理员。");
    }

    /**
     * 执行封禁。
     * @param banDays 限制天数；null 或 <=0 表示永久
     */
    @Transactional
    public void applyBan(Long enterpriseId, String reason, Integer banDays) {
        SysUser ent = userMapper.selectById(enterpriseId);
        if (ent == null) {
            return;
        }
        boolean permanent = banDays == null || banDays <= 0;
        LocalDateTime until = permanent ? null : LocalDateTime.now().plusDays(banDays);
        // 显式 set：永久封禁时 ban_until 需要更新为 NULL（updateById 默认忽略 null）
        userMapper.update(null, new LambdaUpdateWrapper<SysUser>()
                .eq(SysUser::getId, enterpriseId)
                .set(SysUser::getPublishBanned, 1)
                .set(SysUser::getBanReason, reason)
                .set(SysUser::getBanUntil, until));

        String key = Constants.CACHE_PUBLISH_BAN + enterpriseId;
        if (permanent) {
            cacheService.delete(key); // 永久封禁以 DB 为准，避免 0 秒 TTL
        } else {
            cacheService.set(key, "BANNED", banDays * 86400L);
        }
    }

    /** 管理员手动解封 / 到期自动解封。 */
    @Transactional
    public void unban(Long enterpriseId, Long adminId, String remark) {
        SysUser ent = userMapper.selectById(enterpriseId);
        if (ent == null) {
            return;
        }
        // 显式清空封禁原因与截止时间，避免 null 被更新策略忽略
        userMapper.update(null, new LambdaUpdateWrapper<SysUser>()
                .eq(SysUser::getId, enterpriseId)
                .set(SysUser::getPublishBanned, 0)
                .set(SysUser::getBanUntil, null)
                .set(SysUser::getBanReason, null));
        cacheService.delete(Constants.CACHE_PUBLISH_BAN + enterpriseId);
    }
}
