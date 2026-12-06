package com.gym.config;

import java.time.LocalDate;
import java.time.LocalDateTime;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 统一时钟。需求明确要求"系统应提供模拟当前时间"（REQ-F-042）。
 *
 * 【纪律】全项目禁止直接调用 LocalDateTime.now() / LocalDate.now() / new Date()，
 *        一律注入本类取时间，否则冻结顺延、到期提醒、2 小时取消、30 日未入场都无法演示。
 *
 * 配置（application.yml）：
 *   gym.clock.mode: real 或 mock
 *   gym.clock.fixed-datetime: 2026-12-01T09:00:00   （mode=mock 时生效）
 *
 * 运行期切换：PUT /api/admin/clock（仅店长），见 ClockController。
 */
@Component
public class TimeService {

    private volatile String mode;
    private volatile LocalDateTime fixed;

    public TimeService(@Value("${gym.clock.mode:real}") String mode,
                       @Value("${gym.clock.fixed-datetime:}") String fixedDateTime) {
        this.mode = mode;
        this.fixed = parse(fixedDateTime);
    }

    /** 当前时间（业务代码只用这个） */
    public LocalDateTime now() {
        return isMock() ? fixed : LocalDateTime.now();
    }

    /** 今天（业务代码只用这个） */
    public LocalDate today() {
        return now().toLocalDate();
    }

    /** 是否处于模拟模式 */
    public boolean isMock() {
        return "mock".equalsIgnoreCase(mode) && fixed != null;
    }

    public String modeName() {
        return isMock() ? "MOCK" : "REAL";
    }

    public String rawMode() {
        return mode;
    }

    public LocalDateTime fixedDateTime() {
        return fixed;
    }

    /**
     * 运行期切换（仅店长可调）。
     *
     * @param newMode real / mock
     * @param fixedDateTime mock 模式下的固定时间，格式 yyyy-MM-ddTHH:mm:ss；real 模式可传 null
     */
    public synchronized void switchTo(String newMode, String fixedDateTime) {
        if (newMode == null || (!"real".equalsIgnoreCase(newMode) && !"mock".equalsIgnoreCase(newMode))) {
            throw new com.gym.common.BizException(40000, "clock.mode 只能是 real 或 mock");
        }
        LocalDateTime parsed;
        try {
            parsed = parse(fixedDateTime);
        } catch (Exception e) {
            // 用户传了非法时间串，属于参数错误，不能冒到全局兜底变成 50000
            throw new com.gym.common.BizException(40000,
                    "fixedDatetime 格式应为 yyyy-MM-ddTHH:mm:ss（或 yyyy-MM-dd HH:mm:ss）");
        }
        if ("mock".equalsIgnoreCase(newMode) && parsed == null) {
            throw new com.gym.common.BizException(40000, "切换到 mock 时必须提供 fixedDatetime");
        }
        this.fixed = parsed;
        this.mode = newMode.toLowerCase();
    }

    private static LocalDateTime parse(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        // 兼容 "2026-12-01T09:00:00" 与 "2026-12-01 09:00:00"
        return LocalDateTime.parse(text.trim().replace(' ', 'T'));
    }
}
