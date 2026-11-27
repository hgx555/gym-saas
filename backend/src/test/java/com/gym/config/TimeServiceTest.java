package com.gym.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 不需要数据库就能跑的纯单元测试，用于验证"模拟时钟"这个地基。
 * 运行：cd backend && mvn test
 */
class TimeServiceTest {

    @Test
    @DisplayName("mock 模式下时间固定，可用于演示冻结顺延")
    void mockModeReturnsFixedTime() {
        TimeService svc = new TimeService("mock", "2026-12-01T09:00:00");
        assertTrue(svc.isMock());
        assertEquals(LocalDateTime.of(2026, 12, 1, 9, 0), svc.now());
        assertEquals(LocalDate.of(2026, 12, 1), svc.today());
    }

    @Test
    @DisplayName("real 模式下返回真实时间")
    void realModeReturnsNow() {
        TimeService svc = new TimeService("real", "2026-12-01T09:00:00");
        assertFalse(svc.isMock());
        assertTrue(svc.now().isAfter(LocalDateTime.of(2020, 1, 1, 0, 0)));
    }
}
