package com.gym.config;

import java.time.LocalDate;
import java.time.LocalDateTime;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 统一时钟。需求明确要求"系统应提供模拟当前时间"。
 *
 * 【纪律】全项目禁止直接调用 LocalDateTime.now() / LocalDate.now() / new Date()，
 *        一律注入本类取时间，否则冻结顺延、到期提醒、2 小时取消、30 日未入场都无法演示。
 *
 * 配置（application.yml）：
 *   gym.clock.mode: real   或   mock
 *   gym.clock.fixed-datetime: 2026-12-01T09:00:00   （mode=mock 时生效）
 *
 * 后续由成员A增加接口 PUT /api/admin/clock 用于演示现场"时间旅行"。
 */
@Component
public class TimeService {

    private final String mode;
    private final LocalDateTime fixed;

    public TimeService(@Value("${gym.clock.mode:real}") String mode,
                       @Value("${gym.clock.fixed-datetime:}") String fixedDateTime) {
        this.mode = mode;
        this.fixed = (fixedDateTime == null || fixedDateTime.isBlank())
                ? null
                : LocalDateTime.parse(fixedDateTime);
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
}
