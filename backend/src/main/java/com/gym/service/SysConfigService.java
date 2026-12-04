package com.gym.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.gym.entity.SysConfig;
import com.gym.mapper.SysConfigMapper;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * 参数配置读取（REQ-F-060）。
 *
 * 键名以 db/schema.sql 的 seed 为准：
 *   FREEZE.MAX_TIMES_PER_YEAR / FREEZE.MIN_DAYS / FREEZE.MAX_DAYS
 *   COMMISSION.SALES_RATE / COMMISSION.COEF.JUNIOR / COMMISSION.COEF.SENIOR
 *   BOOKING.CANCEL_FREE_HOURS / REMIND.DAYS_BEFORE / INACTIVE.DAYS / BODYTEST.HEART_RATE_UPPER
 */
@Service
public class SysConfigService {

    private final SysConfigMapper configMapper;

    public SysConfigService(SysConfigMapper configMapper) {
        this.configMapper = configMapper;
    }

    public String get(String key, String defaultValue) {
        SysConfig config = configMapper.selectOne(new QueryWrapper<SysConfig>()
                .eq("config_key", key).last("limit 1"));
        return (config == null || config.getConfigValue() == null) ? defaultValue : config.getConfigValue();
    }

    public int getInt(String key, int defaultValue) {
        try {
            return Integer.parseInt(get(key, String.valueOf(defaultValue)).trim());
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    public BigDecimal getDecimal(String key, BigDecimal defaultValue) {
        try {
            return new BigDecimal(get(key, defaultValue.toPlainString()).trim());
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    /** 供店长配置页读取全部参数。 */
    public Map<String, String> all() {
        List<SysConfig> list = configMapper.selectList(new QueryWrapper<SysConfig>().orderByAsc("id"));
        Map<String, String> map = new HashMap<>();
        for (SysConfig c : list) {
            map.put(c.getConfigKey(), c.getConfigValue());
        }
        return map;
    }

    /**
     * 修改参数（REQ-F-060）：只改参数值，不改公式。
     * 已存在则更新，不存在则新增；历史业务不受影响（只在读取时生效）。
     */
    public String update(String key, String value, String remark) {
        if (key == null || key.isBlank()) {
            throw new com.gym.common.BizException(40000, "configKey 不能为空");
        }
        if (value == null || value.isBlank()) {
            throw new com.gym.common.BizException(40000, "configValue 不能为空");
        }
        SysConfig existing = configMapper.selectOne(new QueryWrapper<SysConfig>()
                .eq("config_key", key).last("limit 1"));
        if (existing == null) {
            SysConfig config = new SysConfig();
            config.setConfigKey(key);
            config.setConfigValue(value);
            config.setRemark(remark);
            configMapper.insert(config);
        } else {
            existing.setConfigValue(value);
            if (remark != null) {
                existing.setRemark(remark);
            }
            configMapper.updateById(existing);
        }
        return value;
    }
}
